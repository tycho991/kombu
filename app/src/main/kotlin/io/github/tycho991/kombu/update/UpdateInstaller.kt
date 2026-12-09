package io.github.tycho991.kombu.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.net.toUri
import io.github.tycho991.kombu.recordUpdateError
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URISyntaxException
import java.util.concurrent.TimeUnit

/** How an attempt to install the ready update started. */
enum class InstallStart {
    /** Android has the APK; the result arrives at [InstallResultReceiver]. */
    STARTED,

    /** No update is ready. */
    NOTHING_READY,

    /** Kombu may not install apps; the user has to allow it first. */
    NOT_ALLOWED,

    /** Android could not take the APK, for example because the storage is full. */
    FAILED,

    /** An earlier session of the update is still being installed; no second one is made. */
    UNDER_WAY,
}

/**
 * Installs the ready update with Android's [PackageInstaller] (design D5 of app-updates). [installWhenIdle] waits
 * while [inUse] holds, by asking [control] to try again later; [install] starts at once, for "Install now".
 */
class UpdateInstaller(
    private val context: Context,
    private val preferences: UpdatePreferences,
    private val notifications: UpdateNotifications,
    private val control: UpdateControl,
    /** The installed version code; a ready update that is not newer is dropped instead of installed. */
    private val installedCode: Long,
    /** The lock of the ready update, shared with [UpdateCheck]. */
    private val lock: Mutex,
    /** Whether the user left the app moments ago; then an attempt waits a little, as after leaving. */
    private val justLeft: () -> Boolean = { false },
    private val inUse: suspend () -> Boolean,
) : IdleInstaller {
    private val sessions = OwnSessions(context.packageManager.packageInstaller, preferences) { now(context) }

    override suspend fun installWhenIdle() {
        install(byUser = false)
    }

    /**
     * Under the lock, for a background attempt: why it does not install now, after planning a later try. All its
     * conditions are read under the lock, because the user may change them while the attempt waits for it.
     */
    private suspend fun held(): InstallStart? = when {
        // With automatic updates off, Kombu installs only when the user taps "Install now".
        preferences.ready.first() == null || !preferences.automatic.first() -> InstallStart.NOTHING_READY

        inUse() -> {
            control.retryInstall(IN_USE_RETRY_MINUTES)
            InstallStart.STARTED
        }

        // As after leaving; the retry stays too, because coming back cancels the attempt after leaving.
        justLeft() -> {
            control.installLater(AFTER_LEAVING_MINUTES)
            control.retryInstall(IN_USE_RETRY_MINUTES)
            InstallStart.STARTED
        }

        else -> null
    }

    /**
     * Starts installing the ready update now, without asking whether the app is in use; [byUser] for "Install now".
     * Kombu's latest session is kept while it is under way: when it waits for the user's confirmation, "Install now"
     * opens that confirmation and a background attempt brings its notification back, so a confirmation that is open
     * is never ended and sessions do not pile up. Otherwise a new session is committed.
     */
    suspend fun install(byUser: Boolean): InstallStart =
        // Not cancellable: leaving the screen right after "Install now" must not abandon a half-made session.
        withContext(Dispatchers.IO + NonCancellable) { lock.withLock { installLocked(byUser) } }

    private suspend fun installLocked(byUser: Boolean): InstallStart {
        if (!byUser) held()?.let { return it }
        val ready = installable()
        val latest = preferences.session.first()
        val confirmation = ready?.let { sessions.waitingConfirmation(latest, it.version) }
        return when {
            ready == null -> InstallStart.NOTHING_READY

            !canInstall() -> {
                notifications.notAllowed(ready.version, allowSetting())
                InstallStart.NOT_ALLOWED
            }

            confirmation != null -> {
                if (byUser) openConfirmation(context, confirmation)
                notifications.confirm(ready.version, confirmation)
                InstallStart.STARTED
            }

            // Committed and under way without a confirmation, for example installing: no second install. A session
            // that was never committed, for example because the process died, is replaced, and so is one whose
            // confirmation got lost after a while.
            sessions.underWay(latest) -> if (byUser) InstallStart.UNDER_WAY else InstallStart.STARTED

            // Under the lock, so that dropping the update cannot withdraw in between and miss the new session. The
            // lock is held while the APK is copied into the session, a local write.
            // Leftover sessions and their notification go: nothing waits for the ready version here.
            else -> {
                withdraw()
                commit(ready, byUser)
            }
        }
    }

    /**
     * Under the lock: the ready update, unless it is gone, already installed, or a dev version while Stable is
     * chosen; such an entry is dropped.
     */
    private suspend fun installable(): ReadyUpdate? {
        val ready = preferences.ready.first()
        val stable = preferences.channel.first() == ReleaseChannel.STABLE
        // An update whose success went unreported must not install again, nor a dev version after choosing Stable.
        val stale = ready?.takeIf {
            !it.file.isFile || it.version.code <= installedCode || (stable && !it.version.isStable)
        }
        stale?.let {
            withdraw()
            preferences.clearReady()
            it.file.delete()
        }
        return ready.takeIf { stale == null }
    }

    /** Whether Android's confirmation of the ready update waits in Kombu's latest session. */
    suspend fun confirming(): Boolean {
        val ready = preferences.ready.first() ?: return false
        return sessions.waitingConfirmation(preferences.session.first(), ready.version) != null
    }

    /**
     * Takes back what is under way for a ready update that is dropped: its notification and Kombu's sessions that
     * wait for a confirmation, so that confirming later does not install it anyway.
     */
    fun withdraw() {
        notifications.cancel()
        sessions.abandonAll()
    }

    /**
     * Whether Android installs an update without asking: from Android 12 on, once Kombu installed itself. Only then
     * does leaving the app start an install (design D5); otherwise the checks offer the update.
     */
    fun silent(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && try {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName == context.packageName
    } catch (ignored: PackageManager.NameNotFoundException) {
        false
    }

    /** Whether Android lets Kombu install apps (spec "Permission to install"). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system setting where the user allows Kombu to install apps. */
    fun allowSetting(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    private suspend fun commit(ready: ReadyUpdate, byUser: Boolean): InstallStart {
        val installer = context.packageManager.packageInstaller
        val size = ready.file.length()
        var id: Int? = null
        // Gives up the install because of the failure, which goes to the error log.
        val failed = { failure: Exception ->
            recordUpdateError(context, failure)
            sessions.failed(id)
        }
        return try {
            id = installer.createSession(sessionParams(context.packageName, size))
            // Earlier sessions are abandoned, so only this session's results count (InstallResults).
            preferences.setSession(id, now(context))
            installer.openSession(id).use { session ->
                session.openWrite(APK_NAME, 0, size).use { output ->
                    ready.file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(resultSender(context, ready.version, byUser))
            }
            InstallStart.STARTED
        } catch (cancelled: CancellationException) {
            // An IllegalStateException, too, but not a failure of the session.
            throw cancelled
        } catch (failure: IOException) {
            // The session could not be written, for example on a full storage; the next attempt tries again.
            failed(failure)
        } catch (failure: SecurityException) {
            // A policy forbids installing; the ready update stays.
            failed(failure)
        } catch (failure: IllegalStateException) {
            failed(failure)
        } catch (failure: IllegalArgumentException) {
            failed(failure)
        }
    }

    /** The session's name for the APK, the delay while the app is in use, and the session parameters. */
    companion object {
        private const val APK_NAME = "kombu.apk"

        /** Minutes to wait before trying again while the app is in use. */
        const val IN_USE_RETRY_MINUTES = 15L

        /** Minutes a committed session without a confirmation counts as installing, before it is replaced. */
        const val UNDER_WAY_MINUTES = 30L

        /** Minutes to wait after the user left the app, so that a short switch to another app does not install. */
        const val AFTER_LEAVING_MINUTES = 1L

        /**
         * The parameters of an update of [packageName] with [size] bytes, with no user action where Android allows
         * it (API 31+): once Kombu is the installer of record, after its first confirmed self-update.
         */
        fun sessionParams(packageName: String, size: Long): PackageInstaller.SessionParams =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(size)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
    }
}

/** Kombu's own sessions in Android's package installer. */
private class OwnSessions(
    private val installer: PackageInstaller,
    private val preferences: UpdatePreferences,
    private val now: () -> SessionTime,
) {
    /** The confirmation of [version] Android asked for, while Kombu's [latest] session still waits for it. */
    suspend fun waitingConfirmation(latest: Int?, version: ReleaseVersion): Intent? {
        val kept = preferences.confirmation.first() ?: return null
        // After a day a fresh session is made, in case the kept one is stuck after the user approved it.
        val waiting = kept.session == latest && kept.version == version && committed(kept.session) &&
            madeWithin(TimeUnit.DAYS.toMillis(1))
        return if (waiting) confirmationIntent(kept.uri) else null
    }

    /** Whether [latest] is committed without a confirmation and was made less than the under-way time ago. */
    suspend fun underWay(latest: Int?): Boolean {
        // A session with a kept confirmation waits for the user, possibly for another version; it is not installing.
        val confirming = preferences.confirmation.first()?.session == latest
        return !confirming && madeWithin(TimeUnit.MINUTES.toMillis(UpdateInstaller.UNDER_WAY_MINUTES)) &&
            committed(latest)
    }

    /** Whether the latest session was made less than [millis] ago, by [SessionTime.age]. */
    private suspend fun madeWithin(millis: Long): Boolean {
        val made = preferences.sessionMade.first() ?: return false
        return made.age(now()) < millis
    }

    /** Whether the session [id] is committed and not finished, for example because it waits for a confirmation. */
    fun committed(id: Int?): Boolean = id != null && installer.mySessions.any { it.sessionId == id && it.isCommitted }

    /** Drops the session [id] of a failed attempt, if one was created, so that it leaves nothing behind. */
    fun failed(id: Int?): InstallStart {
        id?.let(::abandon)
        return InstallStart.FAILED
    }

    /** Abandons all of Kombu's sessions. */
    fun abandonAll() {
        installer.mySessions.forEach { abandon(it.sessionId) }
    }

    /** Abandons the session [id]; a session that is gone or already committed is left as it is. */
    fun abandon(id: Int) {
        try {
            installer.abandonSession(id)
        } catch (ignored: SecurityException) {
            // The session is already gone.
        } catch (ignored: IllegalStateException) {
            // The session is committed and can no longer be abandoned.
        }
    }
}

/**
 * Where the result of an install of [version] goes; one intent per version, so that a late result of an older
 * session is told apart. [byUser] marks "Install now", whose confirmation opens at once.
 */
private fun resultSender(context: Context, version: ReleaseVersion, byUser: Boolean) = PendingIntent.getBroadcast(
    context,
    version.code.toInt(),
    Intent(context, InstallResultReceiver::class.java)
        .setPackage(context.packageName)
        .putExtra(InstallResultReceiver.EXTRA_VERSION, version.toString())
        .putExtra(InstallResultReceiver.EXTRA_BY_USER, byUser),
    // Mutable: the package installer adds the status and, if needed, the confirmation to this intent.
    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
).intentSender

/** Opens Android's [confirmation] of an install at once; the notification still offers it if that fails. */
internal fun openConfirmation(context: Context, confirmation: Intent) {
    try {
        context.startActivity(Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (ignored: ActivityNotFoundException) {
        // The notification still offers the confirmation.
    } catch (ignored: SecurityException) {
        // The installer refused the start; the notification still offers the confirmation.
    }
}

/** The confirmation intent stored as [uri], or null if it cannot be read back. */
internal fun confirmationIntent(uri: String): Intent? = try {
    Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)
} catch (ignored: URISyntaxException) {
    null
}

/** The time now, as a session records it; the boot is told apart by Android's boot count, when it can be read. */
internal fun now(context: Context): SessionTime = SessionTime(
    wall = System.currentTimeMillis(),
    elapsed = SystemClock.elapsedRealtime(),
    boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, SessionTime.UNKNOWN_BOOT),
)

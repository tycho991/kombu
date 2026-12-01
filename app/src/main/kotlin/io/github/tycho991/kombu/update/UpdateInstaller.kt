package io.github.tycho991.kombu.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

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
    private val lock: Mutex = Mutex(),
    private val inUse: suspend () -> Boolean,
) : IdleInstaller {
    private val sessions = OwnSessions(context.packageManager.packageInstaller)

    override suspend fun installWhenIdle() {
        if (preferences.ready.first() == null) return
        if (inUse()) control.installLater(IN_USE_RETRY_MINUTES) else install(byUser = false)
    }

    /**
     * Starts installing the ready update now, without asking whether the app is in use. [byUser] for "Install now":
     * the user is on Kombu's screen, so no confirmation of an earlier session is open, and that session is replaced.
     * Otherwise an earlier session that still waits for its confirmation is left to it.
     */
    suspend fun install(byUser: Boolean = true): InstallStart =
        withContext(Dispatchers.IO) { lock.withLock { installLocked(byUser) } }

    private suspend fun installLocked(byUser: Boolean): InstallStart {
        val ready = installable()
        return when {
            ready == null -> InstallStart.NOTHING_READY

            !canInstall() -> {
                notifications.notAllowed(ready.version, allowSetting())
                InstallStart.NOT_ALLOWED
            }

            // Its confirmation may be open right now; one waiting session is enough.
            !byUser && waiting() -> InstallStart.STARTED

            // Under the lock, so that dropping the update cannot withdraw in between and miss the new session; it
            // only writes a local file.
            else -> {
                sessions.abandonAll()
                commit(ready)
            }
        }
    }

    /** Whether Kombu's latest session still waits, for example for the user's confirmation. */
    private suspend fun waiting(): Boolean = sessions.active(preferences.session.first())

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
            preferences.clearReady()
            it.file.delete()
            withdraw()
        }
        return ready.takeIf { stale == null }
    }

    /**
     * Takes back what is under way for a ready update that is dropped: its notification and Kombu's sessions that
     * wait for a confirmation, so that confirming later does not install it anyway.
     */
    fun withdraw() {
        notifications.cancel()
        sessions.abandonAll()
    }

    /** Whether Android lets Kombu install apps (spec "Permission to install"). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system setting where the user allows Kombu to install apps. */
    fun allowSetting(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    private suspend fun commit(ready: ReadyUpdate): InstallStart {
        val installer = context.packageManager.packageInstaller
        val size = ready.file.length()
        var id: Int? = null
        return try {
            id = installer.createSession(sessionParams(context.packageName, size))
            installer.openSession(id).use { session ->
                session.openWrite(APK_NAME, 0, size).use { output ->
                    ready.file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(resultSender(ready.version))
            }
            // Only now: results of other sessions are ignored (InstallResults), and the result of this one is handled
            // under the lock this install holds, so it cannot arrive first.
            preferences.setSession(id)
            InstallStart.STARTED
        } catch (ignored: IOException) {
            // The session could not be written, for example on a full storage; the next attempt tries again.
            failed(id)
        } catch (ignored: SecurityException) {
            // A policy forbids installing; the ready update stays.
            failed(id)
        } catch (ignored: IllegalStateException) {
            failed(id)
        } catch (ignored: IllegalArgumentException) {
            failed(id)
        }
    }

    /** Drops the session [id] of a failed attempt, if one was created, so that it leaves nothing behind. */
    private fun failed(id: Int?): InstallStart {
        id?.let(sessions::abandon)
        return InstallStart.FAILED
    }

    /** One result intent per version, so that a late result of an older session is told apart. */
    private fun resultSender(version: ReleaseVersion) = PendingIntent.getBroadcast(
        context,
        version.code.toInt(),
        Intent(context, InstallResultReceiver::class.java)
            .setPackage(context.packageName)
            .putExtra(InstallResultReceiver.EXTRA_VERSION, version.toString()),
        // Mutable: the package installer adds the status and, if needed, the confirmation to this intent.
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    ).intentSender

    /** The session's name for the APK, the delay while the app is in use, and the session parameters. */
    companion object {
        private const val APK_NAME = "kombu.apk"

        /** Minutes to wait before trying again while the app is in use. */
        const val IN_USE_RETRY_MINUTES = 15L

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
private class OwnSessions(private val installer: PackageInstaller) {
    /** Whether the session [id] still exists, for example because it waits for the user's confirmation. */
    fun active(id: Int?): Boolean = id != null && installer.mySessions.any { it.sessionId == id }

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

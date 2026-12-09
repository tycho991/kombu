package io.github.tycho991.kombu.update

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.WorkManager
import io.github.tycho991.kombu.BuildConfig
import io.github.tycho991.kombu.recordUpdateError
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseClient
import io.github.tycho991.kombu.timers.CookingTimers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

/**
 * The updater of release builds (spec app-updates): its settings, scheduling, checks and installs. With [enabled]
 * false, as in debug builds, nothing is scheduled and the account screen shows only [versionName].
 */
class AppUpdates(
    /** Whether this build updates itself: true in release builds. */
    val enabled: Boolean,
    /** The installed version, as Kombu shows it. */
    val versionName: String,
    /** The installed version code. */
    val installedCode: Long,
    /** The updater's settings and state. */
    val preferences: UpdatePreferences,
    /** Scheduling of checks and installs. */
    val control: UpdateControl,
    override val installer: UpdateInstaller,
    override val check: UpdateCheck,
    override val results: InstallResults,
    /** Records an error where the update gives up in the error log (spec error-log). */
    val recordError: (Throwable) -> Unit = {},
) : UpdateComponents {
    /**
     * Follows the switch for automatic updates, and installs a ready update shortly after the user leaves the app
     * (design D5). Called once when the app starts.
     */
    fun start(scope: CoroutineScope, use: AppUse) {
        if (!enabled) return
        scope.launchSafely { discardInstalled() }
        scope.launchSafely {
            preferences.automatic.keepObserving().distinctUntilChanged().collect { on ->
                if (on) control.startAutomatic() else control.stopAutomatic()
            }
        }
        use.listener = object : AppUse.Listener {
            override fun onLeft() {
                scope.launchSafely {
                    if (!use.screenShown && installAfterLeaving()) {
                        control.installLater(UpdateInstaller.AFTER_LEAVING_MINUTES)
                        // The user may have come back meanwhile, and onReturned found nothing to cancel yet.
                        if (use.screenShown) control.cancelPendingInstall()
                    }
                }
            }

            override fun onReturned() {
                control.cancelPendingInstall()
            }
        }
    }

    /**
     * Whether leaving the app should start an install: an update is ready and Android installs it without asking.
     * Otherwise the checks offer it, so that leaving does not bring a notification each time; a confirmation that
     * already waits is offered by its notification.
     */
    private suspend fun installAfterLeaving(): Boolean {
        val silent = installer.silent() && installer.canInstall()
        val wanted = preferences.automatic.first() && preferences.ready.first() != null
        return wanted && silent && !installer.confirming()
    }

    /**
     * The version Kombu now runs, if it was updated since it ran last, so that the app says so once (spec "After an
     * update"). Also deletes a ready update that is not newer than the running version.
     */
    suspend fun takeUpdatedVersion(): String? = try {
        discardInstalled()
        preferences.takeVersionChange(versionName)
    } catch (failure: IOException) {
        // The updater's state cannot be read; no message rather than a crash.
        recordError(failure)
        null
    }

    /** Launches [block]; a storage error of the updater's state is not worth a crash, the next run tries again. */
    private fun CoroutineScope.launchSafely(block: suspend () -> Unit) = launch {
        try {
            block()
        } catch (failure: IOException) {
            // The next start, leave or check tries again.
            recordError(failure)
        }
    }

    /** Deletes a ready update that is not newer than the running version, for example after it was installed. */
    private suspend fun discardInstalled(): Unit = withContext(Dispatchers.IO + NonCancellable) {
        check.lock.withLock {
            preferences.ready.first()?.takeIf { it.version.code <= installedCode }?.let { drop(it) }
        }
    }

    /**
     * Follows [channel] from the next check on (spec "Update channel"). On Stable, a dev update that is ready is
     * dropped, so that Kombu does not install it after the user chose Stable.
     */
    suspend fun choose(channel: ReleaseChannel) {
        // Not cancellable as a whole: leaving the screen must not store Stable but keep a dev update. A check that is
        // still downloading a dev version reads the channel again before it stores the download.
        withContext(Dispatchers.IO + NonCancellable) {
            preferences.setChannel(channel)
            if (channel == ReleaseChannel.STABLE) {
                check.lock.withLock {
                    preferences.ready.first()?.takeIf { !it.version.isStable }?.let {
                        drop(it)
                        control.cancelPendingInstall()
                    }
                }
            }
        }
    }

    /** Forgets [ready] before deleting its file, so that an interruption leaves no entry without a file. */
    private suspend fun drop(ready: ReadyUpdate) {
        installer.withdraw()
        preferences.clearReady()
        ready.file.delete()
    }

    /** Creates the app's updater. */
    companion object {

        private const val DATASTORE_NAME = "updates"
        private const val DOWNLOAD_DIRECTORY = "updates"

        /** The updater of this build, looking in its configured repository with [http]. */
        fun create(context: Context, http: OkHttpClient, timers: CookingTimers, use: AppUse): AppUpdates {
            val preferences = UpdatePreferences(
                PreferenceDataStoreFactory.create(
                    // A damaged file starts over: the updater's state is a cache that the next check rebuilds, and the
                    // user's switch is unknown, so automatic updates start off rather than turning on unasked.
                    corruptionHandler = ReplaceFileCorruptionHandler { UpdatePreferences.AFTER_DAMAGE },
                    produceFile = { context.preferencesDataStoreFile(DATASTORE_NAME) },
                ),
            )
            val control = UpdateScheduler(WorkManager.getInstance(context))
            val installedCode = BuildConfig.VERSION_CODE.toLong()
            val lock = Mutex()
            val notifications = UpdateNotifications(context)
            val installer = UpdateInstaller(
                context,
                preferences,
                notifications,
                control,
                installedCode,
                lock,
                justLeft = { use.leftWithin(UpdateInstaller.AFTER_LEAVING_MINUTES) },
            ) {
                use.screenShown || timers.timers.first().isNotEmpty()
            }
            return AppUpdates(
                enabled = BuildConfig.UPDATER,
                versionName = BuildConfig.VERSION_NAME,
                installedCode = installedCode,
                preferences = preferences,
                control = control,
                installer = installer,
                check = UpdateCheck(
                    releases = GitHubReleases(ReleaseClient(http, BuildConfig.UPDATE_REPOSITORY)),
                    preferences = preferences,
                    directory = File(context.noBackupFilesDir, DOWNLOAD_DIRECTORY),
                    installedCode = installedCode,
                    lock = lock,
                    withdraw = installer::withdraw,
                ),
                results = InstallResults(
                    preferences,
                    notifications,
                    lock,
                    sessionExists = { id ->
                        context.packageManager.packageInstaller.mySessions.any { it.sessionId == id }
                    },
                    abandonSession = { id -> abandonQuietly(context, id) },
                    openNow = { confirmation -> if (use.screenShown) openConfirmation(context, confirmation) },
                    recordError = { recordUpdateError(context, it) },
                ),
                recordError = { recordUpdateError(context, it) },
            )
        }
    }
}

/** Abandons Kombu's install session [id]; one that is gone or committed is left as it is. */
private fun abandonQuietly(context: Context, id: Int) {
    try {
        context.packageManager.packageInstaller.abandonSession(id)
    } catch (ignored: SecurityException) {
        // Already gone.
    } catch (ignored: IllegalStateException) {
        // Already handed to the installer.
    }
}

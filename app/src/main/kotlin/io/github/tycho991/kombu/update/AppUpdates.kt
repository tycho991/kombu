package io.github.tycho991.kombu.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.WorkManager
import io.github.tycho991.kombu.BuildConfig
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseClient
import io.github.tycho991.kombu.timers.CookingTimers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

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
) : UpdateComponents {
    /**
     * Follows the switch for automatic updates, and installs a ready update shortly after the user leaves the app
     * (design D5). Called once when the app starts.
     */
    fun start(scope: CoroutineScope, use: AppUse) {
        if (!enabled) return
        scope.launch { discardInstalled() }
        scope.launch {
            preferences.automatic.distinctUntilChanged().collect { on ->
                if (on) control.startAutomatic() else control.stopAutomatic()
            }
        }
        use.listener = object : AppUse.Listener {
            override fun onLeft() {
                scope.launch {
                    if (preferences.ready.first() != null && !use.screenShown) {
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
     * The version Kombu now runs, if it was updated since it ran last, so that the app says so once (spec "After an
     * update"). Also deletes a ready update that is not newer than the running version.
     */
    suspend fun takeUpdatedVersion(): String? {
        discardInstalled()
        return preferences.takeVersionChange(versionName)
    }

    /** Deletes a ready update that is not newer than the running version, for example after it was installed. */
    private suspend fun discardInstalled(): Unit = withContext(Dispatchers.IO) {
        check.lock.withLock {
            preferences.ready.first()?.takeIf { it.version.code <= installedCode }?.let { drop(it) }
        }
    }

    /**
     * Follows [channel] from the next check on (spec "Update channel"). On Stable, a dev update that is ready is
     * dropped, so that Kombu does not install it after the user chose Stable.
     */
    suspend fun choose(channel: ReleaseChannel) {
        preferences.setChannel(channel)
        if (channel != ReleaseChannel.STABLE) return
        // A check that is still downloading a dev version reads the channel again before it stores the download.
        withContext(Dispatchers.IO) {
            check.lock.withLock {
                preferences.ready.first()?.takeIf { !it.version.isStable }?.let {
                    drop(it)
                    control.cancelPendingInstall()
                }
            }
        }
    }

    /** Forgets [ready] before deleting its file, so that an interruption leaves no entry without a file. */
    private suspend fun drop(ready: ReadyUpdate) {
        preferences.clearReady()
        ready.file.delete()
        installer.withdraw()
    }

    /** Creates the app's updater. */
    companion object {
        /** Opens Android's [confirmation] of an install at once, while a screen of Kombu is shown. */
        private fun openConfirmation(context: Context, confirmation: Intent) {
            try {
                context.startActivity(Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (ignored: ActivityNotFoundException) {
                // The notification still offers the confirmation.
            }
        }

        private const val DATASTORE_NAME = "updates"
        private const val DOWNLOAD_DIRECTORY = "updates"

        /** The updater of this build, looking in its configured repository with [http]. */
        fun create(context: Context, http: OkHttpClient, timers: CookingTimers, use: AppUse): AppUpdates {
            val preferences = UpdatePreferences(
                PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile(DATASTORE_NAME) }),
            )
            val control = UpdateScheduler(WorkManager.getInstance(context))
            val installedCode = BuildConfig.VERSION_CODE.toLong()
            val lock = Mutex()
            val notifications = UpdateNotifications(context)
            val installer = UpdateInstaller(context, preferences, notifications, control, installedCode, lock) {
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
                results = InstallResults(preferences, notifications, lock) { confirmation ->
                    if (use.screenShown) openConfirmation(context, confirmation)
                },
            )
        }
    }
}

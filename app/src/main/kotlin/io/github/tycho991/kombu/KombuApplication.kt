package io.github.tycho991.kombu

import android.app.Application
import androidx.work.Configuration
import io.github.tycho991.kombu.sync.SyncEngineProvider
import io.github.tycho991.kombu.sync.SyncRunner
import io.github.tycho991.kombu.update.AppUse
import io.github.tycho991.kombu.update.UpdateComponents
import io.github.tycho991.kombu.update.UpdateComponentsProvider

/**
 * Holds the [AppContainer] for the lifetime of the process and gives the sync and update workers their parts. As a
 * [Configuration.Provider], it lets WorkManager initialise itself on first use.
 */
class KombuApplication :
    Application(),
    SyncEngineProvider,
    UpdateComponentsProvider,
    Configuration.Provider {
    /** Counts the shown screens from the start, so that the updater never installs while the app is in use. */
    private val use = AppUse()

    /** Tells a cold start from the other starts (design D8 of app-icon). */
    internal val starts = ProcessStarts()

    /** Created on first use, so that tests and the system can start the app cheaply. */
    val container: AppContainer by lazy { AppContainer(this, use) }

    // The sync and update workers and the update receivers reach Kombu here; a process they started is not started
    // to show an activity (design D8 of app-icon).
    override val syncRunner: SyncRunner
        get() {
            starts.ranInBackground()
            return container.syncRunner
        }

    override val updateComponents: UpdateComponents
        get() {
            starts.ranInBackground()
            return container.updates
        }

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(use)
    }
}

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

    /** Tells a cold start from the other starts (design D8 of app-icon); set when the process starts. */
    internal var starts = ProcessStarts(startedForLaunch = false)
        private set

    /** Created on first use, so that tests and the system can start the app cheaply. */
    val container: AppContainer by lazy { AppContainer(this, use) }

    override val syncRunner: SyncRunner get() = container.syncRunner

    override val updateComponents: UpdateComponents get() = container.updates

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        starts = ProcessStarts(ProcessStarts.startedForLaunch())
        registerActivityLifecycleCallbacks(use)
    }
}

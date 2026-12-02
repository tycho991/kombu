package io.github.tycho991.kombu

import android.app.Application
import android.os.Handler
import android.os.Looper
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

    override val syncRunner: SyncRunner get() = container.syncRunner

    override val updateComponents: UpdateComponents get() = container.updates

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // Runs after the first activity only when the process was started to show it (design D8 of app-icon).
        Handler(Looper.getMainLooper()).post(starts::onFirstPost)
        registerActivityLifecycleCallbacks(use)
    }
}

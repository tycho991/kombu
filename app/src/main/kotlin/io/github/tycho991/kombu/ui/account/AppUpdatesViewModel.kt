package io.github.tycho991.kombu.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.releaseclient.ReleaseChannel
import io.github.tycho991.kombu.releaseclient.ReleaseVersion
import io.github.tycho991.kombu.update.AppUpdates
import io.github.tycho991.kombu.update.InstallStart
import io.github.tycho991.kombu.update.ManualCheck
import io.github.tycho991.kombu.update.keepObserving
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

/** What the account screen's section "App" shows (spec app-updates, "Version and update controls"). */
data class AppUpdatesUiState(
    /** The installed version. */
    val versionName: String,
    /** Whether this build updates itself; without it, only the version is shown. */
    val enabled: Boolean = false,
    val channel: ReleaseChannel = ReleaseChannel.STABLE,
    val automatic: Boolean = true,
    /** Whether Stable is chosen while a dev version runs and no update is ready, so Kombu waits for a newer one. */
    val waitingForStable: Boolean = false,
    /** Whether Android lets Kombu install apps (spec "Permission to install"). */
    val canInstall: Boolean = true,
    /** The update that is ready to install. */
    val ready: ReleaseVersion? = null,
    val manual: ManualCheck = ManualCheck.Idle,
    /** Whether the last "Install now" could not hand the update to Android. */
    val installFailed: Boolean = false,
    /** Whether the last "Install now" found the update already being installed. */
    val installing: Boolean = false,
)

/** The section "App" of the account screen: the version, the channel, the switch and the update actions. */
class AppUpdatesViewModel(private val updates: AppUpdates) : ViewModel() {
    private val installedIsDev = ReleaseVersion.parse(updates.versionName)?.isStable == false
    private val canInstall = MutableStateFlow(allowed())
    private val installFailed = MutableStateFlow(false)

    /** The version "Install now" found already being installed; the hint holds only while it is still ready. */
    private val installing = MutableStateFlow<ReleaseVersion?>(null)

    /** The state of the section. */
    val state: StateFlow<AppUpdatesUiState> = combine(
        combine(updates.preferences.channel, updates.preferences.automatic, ::Pair),
        updates.preferences.ready,
        updates.control.manual,
        canInstall,
        combine(installFailed, installing, ::Pair),
    ) { (channel, automatic), ready, manual, allowed, (failed, underWay) ->
        AppUpdatesUiState(
            versionName = updates.versionName,
            enabled = updates.enabled,
            channel = channel,
            automatic = automatic,
            waitingForStable = channel == ReleaseChannel.STABLE && installedIsDev && ready == null,
            canInstall = allowed,
            ready = ready?.version,
            manual = manual,
            installFailed = failed,
            installing = underWay != null && underWay == ready?.version,
        )
    }.keepObserving()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppUpdatesUiState(updates.versionName, updates.enabled))

    /** Follows [channel] from the next check on (spec "Update channel"). */
    fun choose(channel: ReleaseChannel) {
        viewModelScope.launch { ignoringStorageErrors { updates.choose(channel) } }
    }

    /** Turns automatic updates on or off; the updater starts or stops its checks. */
    fun setAutomatic(on: Boolean) {
        viewModelScope.launch { ignoringStorageErrors { updates.preferences.setAutomatic(on) } }
    }

    /** Looks for an update now, also over mobile data. */
    fun checkNow() {
        installFailed.value = false
        installing.value = null
        updates.control.checkNow()
    }

    /** Installs the ready update at once, as the user asked (spec "Installing at once"). */
    fun installNow() {
        viewModelScope.launch {
            val start = try {
                updates.installer.install(byUser = true)
            } catch (failure: IOException) {
                updates.recordError(failure)
                InstallStart.FAILED
            }
            installFailed.value = start == InstallStart.FAILED
            installing.value = if (start == InstallStart.UNDER_WAY) readyVersion() else null
            if (start == InstallStart.NOT_ALLOWED) canInstall.value = false
        }
    }

    /** Reads again whether Kombu may install apps, for example after the user came back from the setting. */
    fun refresh() {
        canInstall.value = allowed()
    }

    /** The ready version, or null if it cannot be read. */
    private suspend fun readyVersion(): ReleaseVersion? = try {
        updates.preferences.ready.first()?.version
    } catch (ignored: IOException) {
        null
    }

    /** Runs [block]; a storage error of the updater's state leaves the screen as it is instead of crashing. */
    private suspend fun ignoringStorageErrors(block: suspend () -> Unit) {
        try {
            block()
        } catch (failure: IOException) {
            // The state flows still show what is stored.
            updates.recordError(failure)
        }
    }

    // Builds without the updater do not declare the install permission, and Android throws when they ask.
    private fun allowed(): Boolean = !updates.enabled || updates.installer.canInstall()
}

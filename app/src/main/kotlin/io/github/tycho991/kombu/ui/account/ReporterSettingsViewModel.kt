package io.github.tycho991.kombu.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.report.Reporting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The reporter's part of the section "App": the switch and the GitHub sign-in (task 5.2 of in-app-bug-reporter). */
class ReporterSettingsViewModel(private val reporting: Reporting) : ViewModel() {
    private val signedOut = MutableStateFlow(false)

    /** The state of the reporter's part. */
    val state: StateFlow<ReporterSettingsState> =
        combine(reporting.preferences.enabled, reporting.account.account, signedOut) { on, account, out ->
            ReporterSettingsState(on, account != null, account?.login, signedOut = out && account == null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ReporterSettingsState())

    init {
        // A new sign-in ends the hint for good, also if GitHub later refuses it and Kombu forgets it.
        viewModelScope.launch { reporting.account.account.filterNotNull().collect { signedOut.value = false } }
    }

    /** Turns the reporter on or off. */
    fun setEnabled(on: Boolean) {
        viewModelScope.launch { reporting.preferences.setEnabled(on, reporting.clock()) }
    }

    /** Deletes the GitHub sign-in from the device; revoking it is left to GitHub's page (design D3). */
    fun signOut() {
        viewModelScope.launch {
            reporting.account.clear()
            signedOut.value = true
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

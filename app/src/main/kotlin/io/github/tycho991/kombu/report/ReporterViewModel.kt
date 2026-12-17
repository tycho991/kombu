package io.github.tycho991.kombu.report

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.bugreport.AppState
import io.github.tycho991.kombu.bugreport.ErrorLog
import io.github.tycho991.kombu.bugreport.IssueText
import io.github.tycho991.kombu.bugreport.Report
import io.github.tycho991.kombu.bugreport.ReportKind
import io.github.tycho991.kombu.bugreport.Screen
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Where the report UI is (design D8 of in-app-bug-reporter). */
sealed interface ReportPhase {
    /** Nothing open. */
    data object Closed : ReportPhase

    /** The report sheet with the draft. */
    data object Draft : ReportPhase

    /**
     * The preview of exactly what is sent.
     *
     * @property text the issue's title and body.
     */
    data class Preview(val text: IssueText) : ReportPhase

    /** Talking to GitHub: asking for a code, renewing the sign-in or sending. */
    data object Working : ReportPhase

    /**
     * Waiting for the user to allow Kombu on GitHub.
     *
     * @property userCode the code to enter there.
     * @property verificationUri the page where it is entered.
     */
    data class SigningIn(val userCode: String, val verificationUri: String) : ReportPhase

    /**
     * The issue was created.
     *
     * @property number its number.
     * @property url its page.
     */
    data class Sent(val number: Int, val url: String) : ReportPhase

    /**
     * The report could not be sent; the draft is kept.
     *
     * @property reason why.
     */
    data class Failed(val reason: ReportFailure) : ReportPhase

    /** Kombu ended with a crash last time: asks whether to report it (spec "Crash prompt at the next start"). */
    data object CrashPrompt : ReportPhase
}

/** Why a report was not sent (spec bug-reporting, "A failed send keeps the draft", "Signing in to GitHub"). */
enum class ReportFailure {
    /** There is no network. */
    OFFLINE,

    /** GitHub refused the report. */
    REFUSED,

    /** The repository takes no issues. */
    ISSUES_DISABLED,

    /** GitHub could not be reached or answered with an error of its own. */
    UNREACHABLE,

    /** The user refused Kombu's access on GitHub. */
    SIGN_IN_DENIED,

    /** The code expired before the user entered it. */
    CODE_EXPIRED,

    /** GitHub refused the sign-in, such as for a configuration error of the GitHub App. */
    SIGN_IN_REFUSED,

    /** The stored sign-in is no longer accepted: the user must sign in again. */
    SIGN_IN_AGAIN,
}

/**
 * What the report UI shows.
 *
 * @property enabled whether the reporter is on.
 * @property phase where the report UI is.
 * @property draft the report being written.
 */
data class ReporterUiState(
    val enabled: Boolean = false,
    val phase: ReportPhase = ReportPhase.Closed,
    val draft: ReportDraft = ReportDraft(),
)

/**
 * The report flow (design D2, D4, D8 and D9 of in-app-bug-reporter): the draft, the preview, the GitHub sign-in when
 * needed, and sending. Nothing is sent without the user's confirmation in the preview, and nothing is ever retried in
 * the background.
 */
class ReporterViewModel(private val reporting: Reporting) : ViewModel() {
    private val phase = MutableStateFlow<ReportPhase>(ReportPhase.Closed)
    private val drafts = MutableStateFlow(ReportDraft())

    /** Counts each opening and closing, so that a load that finishes after the sheet was closed opens nothing. */
    private val openings = AtomicInteger(0)

    /** The opening whose draft is still loading, or 0; the crash prompt waits while one loads. */
    private val loading = AtomicInteger(0)

    /**
     * Whether a crash prompt was held back because the sheet was open or loading; closing the sheet checks again.
     * A report the user sent by hand does not clear it: Kombu cannot tell whether the crash reached GitHub, since the
     * issue text drops the oldest log entries to fit, so it rather asks once more.
     */
    private val crashWaiting = AtomicBoolean(false)

    /** The time of the crash the prompt last showed for, or 0; stored too, but this is known at once. */
    private val shownCrash = AtomicLong(0L)

    /** Whether a crash prompt is held back until the sheet closes; for tests. */
    @get:VisibleForTesting
    internal val crashPromptWaiting: Boolean get() = crashWaiting.get()

    private val draftState = mutableStateOf(ReportDraft())
    private var snapshot: Deferred<AppState>? = null
    private var work: Job? = null
    private var lastText: IssueText? = null
    private val signInCancelled = AtomicBoolean(false)
    private val sender = ReportSender(reporting, { phase.value = it }, signInCancelled::get)

    /** What the report UI shows. */
    val state: StateFlow<ReporterUiState> =
        combine(reporting.preferences.enabled, phase, drafts, ::ReporterUiState)
            .stateIn(viewModelScope, SharingStarted.Eagerly, ReporterUiState())

    /**
     * The report being written, as Compose state that changes at once: text fields read it rather than [state], which
     * follows a little later, so that fast typing loses no character.
     */
    var draft: ReportDraft
        get() = draftState.value
        private set(value) {
            draftState.value = value
            drafts.value = value
        }

    /** Opens the report sheet for [screen], the screen the button was tapped on, with the stored draft. */
    fun open(screen: Screen) {
        start(screen) { it ?: ReportDraft() }
    }

    /**
     * Asks once per crash whether to report it: when the reporter is on and the log's newest crash is newer than
     * the prompted one. The prompted time is stored as soon as the prompt shows (design D9).
     */
    fun checkCrash() {
        viewModelScope.launch {
            val crash = withContext(Dispatchers.IO) { reporting.errorLog.newestCrash() } ?: return@launch
            val prompted = reporting.preferences.promptedCrashAt.first()
            if (!reporting.preferences.enabled.first() || (prompted != null && crash.time <= prompted)) return@launch
            // Checked after the last suspension: another check may have shown the prompt meanwhile.
            if (crash.time <= shownCrash.get()) return@launch
            // Not while the sheet is open or a sheet the user opened is loading: a loading sheet would replace the
            // prompt, which would then never show again. Closing the sheet checks again.
            if (phase.value != ReportPhase.Closed || loading.get() != 0) {
                crashWaiting.set(true)
            } else {
                phase.value = ReportPhase.CrashPrompt
                // Kept at once, so that no other check sees the crash as new before the stored time is written.
                shownCrash.set(crash.time)
                try {
                    reporting.preferences.setPromptedCrashAt(crash.time)
                } catch (_: IOException) {
                    // Not stored: shownCrash still keeps the prompt from coming back in this session.
                }
            }
        }
    }

    /** Opens the sheet for the crash as a bug with the app state and the error log. */
    fun reportCrash(screen: Screen) {
        start(screen) {
            (it ?: ReportDraft()).copy(
                kind = ReportKind.BUG,
                includeState = true,
                includeLog = true,
            )
        }
    }

    /** Changes the current draft by [change] and saves it. */
    fun edit(change: (ReportDraft) -> ReportDraft) {
        val changed = change(draft)
        val limited = changed.copy(description = changed.description.take(ReportDraft.MAX_DESCRIPTION))
        draft = limited
        viewModelScope.launch { reporting.drafts.save(limited) }
    }

    /** Shows the preview of exactly what is sent, if the title is not blank. */
    fun preview() {
        val current = draft
        if (!current.sendable) return
        viewModelScope.launch {
            val log = if (current.includeLog) withContext(Dispatchers.IO) { reporting.errorLog.entries() } else null
            val report = Report(
                kind = current.kind,
                title = current.title,
                description = current.description,
                appVersion = reporting.state.system.version,
                state = if (current.includeState) snapshot?.await() else null,
                log = log?.let(::ErrorLog),
            )
            phase.value = ReportPhase.Preview(IssueText.of(report))
        }
    }

    /**
     * Back from the preview or a failure to the draft, unchanged. Not while Kombu talks to GitHub: an issue might be
     * created already, and the user would not learn of it (design D4).
     */
    fun back() {
        if (phase.value == ReportPhase.Working) return
        work?.cancel()
        phase.value = ReportPhase.Draft
    }

    /** Sends the previewed report, signing in to GitHub first when needed; also the retry after a failure. */
    fun confirm() {
        val text = (phase.value as? ReportPhase.Preview)?.text ?: lastText ?: return
        lastText = text
        work?.cancel()
        signInCancelled.set(false)
        phase.value = ReportPhase.Working
        work = viewModelScope.launch {
            val result = sender.send(text)
            if (result is ReportPhase.Sent) draft = ReportDraft()
            phase.value = result
        }
    }

    /** Stops waiting for the GitHub sign-in; the draft stays. */
    fun cancelSignIn() {
        if (phase.value == ReportPhase.Working) return
        signInCancelled.set(true)
        work?.cancel()
        phase.value = ReportPhase.Draft
    }

    /** Closes the report UI; an unsent draft stays. Not while Kombu talks to GitHub; see [back]. */
    fun close() {
        if (phase.value == ReportPhase.Working) return
        signInCancelled.set(true)
        work?.cancel()
        openings.incrementAndGet()
        loading.set(0)
        phase.value = ReportPhase.Closed
        if (crashWaiting.getAndSet(false)) checkCrash()
    }

    /** Discards the draft. */
    fun discard() {
        draft = ReportDraft()
        viewModelScope.launch { reporting.drafts.clear() }
    }

    private fun start(screen: Screen, initial: (ReportDraft?) -> ReportDraft) {
        val opening = openings.incrementAndGet()
        loading.set(opening)
        lastText = null
        snapshot = viewModelScope.async { reporting.state.snapshot(screen) }
        viewModelScope.launch {
            // A load for an opening dropped before it read the draft stores nothing, so the stored draft stays as the
            // user left it.
            val loaded = reporting.drafts.load { stored -> if (opening == openings.get()) initial(stored) else null }
            loading.compareAndSet(opening, 0)
            if (loaded == null || opening != openings.get()) return@launch
            draft = loaded
            phase.value = ReportPhase.Draft
        }
    }
}

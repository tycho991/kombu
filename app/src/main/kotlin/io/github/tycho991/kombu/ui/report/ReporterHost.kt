package io.github.tycho991.kombu.ui.report

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.report.LocalScreenTracker
import io.github.tycho991.kombu.report.ReportPhase
import io.github.tycho991.kombu.report.ReporterViewModel
import io.github.tycho991.kombu.report.Reporting
import io.github.tycho991.kombu.report.ScreenTracker
import io.github.tycho991.kombu.ui.BusyWhile

/** The size of the report button (design D8 of in-app-bug-reporter). */
private val ButtonSize = 40.dp

/** The opacity of the report button, so that it covers little of what lies below. */
private const val BUTTON_ALPHA = 0.6f

/**
 * Wraps all of Kombu, signed in or not (design D8 of in-app-bug-reporter): while the reporter is on, it draws the
 * report button at the right edge at half height, and it owns the report UI as a full-screen dialog, so that opening
 * it never changes the screen being reported. Without [reporting], it shows [content] alone. It asks once per start
 * whether to report a crash.
 */
@Composable
fun ReporterHost(reporting: Reporting?, content: @Composable () -> Unit) {
    val tracker = remember { ScreenTracker() }
    CompositionLocalProvider(LocalScreenTracker provides tracker) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (reporting != null) Reporter(reporting, tracker)
        }
    }
}

@Composable
private fun Reporter(reporting: Reporting, tracker: ScreenTracker) {
    val model: ReporterViewModel =
        viewModel(factory = viewModelFactory { initializer { ReporterViewModel(reporting) } })
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.checkCrash() }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (state.enabled && state.phase == ReportPhase.Closed) {
            FilledTonalIconButton(
                onClick = { model.open(tracker.current) },
                modifier = Modifier.align(Alignment.CenterEnd).size(ButtonSize).alpha(BUTTON_ALPHA),
            ) {
                Icon(painterResource(R.drawable.ic_bug_report), stringResource(R.string.report_button))
            }
        }
    }
    when (state.phase) {
        ReportPhase.Closed -> Unit

        ReportPhase.CrashPrompt -> {
            BusyWhile()
            AlertDialog(
                onDismissRequest = model::close,
                title = { Text(stringResource(R.string.report_crash_title)) },
                text = { Text(stringResource(R.string.report_crash_text)) },
                confirmButton = {
                    TextButton(onClick = { model.reportCrash(tracker.current) }) {
                        Text(stringResource(R.string.report_crash_report))
                    }
                },
                dismissButton = {
                    TextButton(onClick = model::close) { Text(stringResource(R.string.report_crash_dismiss)) }
                },
            )
        }

        else -> ReportSheet(state, model)
    }
}

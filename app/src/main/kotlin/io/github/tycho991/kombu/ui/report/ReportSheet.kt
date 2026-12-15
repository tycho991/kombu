package io.github.tycho991.kombu.ui.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.bugreport.IssueText
import io.github.tycho991.kombu.bugreport.ReportKind
import io.github.tycho991.kombu.report.ReportDraft
import io.github.tycho991.kombu.report.ReportPhase
import io.github.tycho991.kombu.report.ReporterUiState
import io.github.tycho991.kombu.report.ReporterViewModel
import io.github.tycho991.kombu.ui.BusyWhile

private val SheetPadding = 16.dp
private val Spacing = 12.dp

/** The report UI as a full-screen dialog (design D8): the draft, the preview, and the way to GitHub. */
@Composable
internal fun ReportSheet(state: ReporterUiState, model: ReporterViewModel) {
    BusyWhile()
    Dialog(
        onDismissRequest = model::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = model::close, enabled = state.phase != ReportPhase.Working) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.report_close))
                    }
                    Text(stringResource(R.string.report_sheet_title), style = MaterialTheme.typography.titleLarge)
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(SheetPadding),
                    verticalArrangement = Arrangement.spacedBy(Spacing),
                ) {
                    when (val phase = state.phase) {
                        is ReportPhase.Preview -> Preview(phase.text, model)
                        else -> if (phase == ReportPhase.Draft) Draft(model.draft, model) else Progress(phase, model)
                    }
                }
            }
        }
    }
}

/** The report sheet (spec bug-reporting, "The report sheet", "App state and error log are optional"). */
@Composable
private fun Draft(draft: ReportDraft, model: ReporterViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        listOf(ReportKind.BUG to R.string.report_kind_bug, ReportKind.WISH to R.string.report_kind_wish)
            .forEach { (kind, label) ->
                FilterChip(
                    selected = draft.kind == kind,
                    onClick = { model.edit { it.withKind(kind) } },
                    label = { Text(stringResource(label)) },
                )
            }
    }
    OutlinedTextField(
        value = draft.title,
        onValueChange = { title -> model.edit { it.copy(title = title) } },
        label = { Text(stringResource(R.string.report_title_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = draft.description,
        onValueChange = { text -> model.edit { it.copy(description = text) } },
        label = { Text(stringResource(R.string.report_description_label)) },
        supportingText = {
            Text(
                stringResource(
                    R.string.report_description_count,
                    draft.description.length,
                    ReportDraft.MAX_DESCRIPTION,
                ),
            )
        },
        minLines = 5,
        modifier = Modifier.fillMaxWidth(),
    )
    Include(
        R.string.report_include_state,
        R.string.report_include_state_hint,
        draft.includeState,
    ) { on -> model.edit { it.copy(includeState = on) } }
    Include(R.string.report_include_log, R.string.report_include_log_hint, draft.includeLog) { on ->
        model.edit { it.copy(includeLog = on) }
    }
    Button(onClick = model::preview, enabled = draft.sendable, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.report_preview_action))
    }
    if (!draft.empty) {
        TextButton(onClick = model::discard) { Text(stringResource(R.string.report_discard)) }
    }
}

@Composable
private fun Include(label: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.padding(start = Spacing)) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Exactly what is sent, with the note that issues are public (spec bug-reporting, "Preview before sending"). */
@Composable
private fun Preview(text: IssueText, model: ReporterViewModel) {
    Text(stringResource(R.string.report_preview_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.report_preview_public),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing)) {
            Text(text.title, style = MaterialTheme.typography.titleMedium)
            Text(text.body, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        TextButton(onClick = model::back) { Text(stringResource(R.string.report_back)) }
        Button(onClick = model::confirm) { Text(stringResource(R.string.report_send)) }
    }
}

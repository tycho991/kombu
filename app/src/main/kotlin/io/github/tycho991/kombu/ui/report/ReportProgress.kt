package io.github.tycho991.kombu.ui.report

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.report.ReportFailure
import io.github.tycho991.kombu.report.ReportPhase
import io.github.tycho991.kombu.report.ReporterViewModel

private val Spacing = 12.dp

/** The way to GitHub after the preview: waiting, the sign-in, the result. */
@Composable
internal fun Progress(phase: ReportPhase, model: ReporterViewModel) {
    when (phase) {
        is ReportPhase.SigningIn -> SigningIn(phase, model)

        is ReportPhase.Sent -> Sent(phase, model)

        is ReportPhase.Failed -> Failed(phase.reason, model)

        else -> {
            CircularProgressIndicator()
            Text(stringResource(R.string.report_working), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/**
 * The code to enter on GitHub (spec bug-reporting, "Signing in to GitHub"): copied to the clipboard and the
 * verification page opened once when it is shown.
 */
@Composable
private fun SigningIn(phase: ReportPhase.SigningIn, model: ReporterViewModel) {
    val context = LocalContext.current
    val label = stringResource(R.string.report_code_label)
    LaunchedEffect(phase.userCode) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, phase.userCode))
        openPage(context, phase.verificationUri)
    }
    Text(stringResource(R.string.report_sign_in_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.report_sign_in_text), style = MaterialTheme.typography.bodyLarge)
    Text(phase.userCode, style = MaterialTheme.typography.displaySmall)
    CircularProgressIndicator()
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        TextButton(onClick = model::cancelSignIn) { Text(stringResource(R.string.report_cancel)) }
        OutlinedButton(onClick = { openPage(context, phase.verificationUri) }) {
            Text(stringResource(R.string.report_sign_in_open))
        }
    }
}

/** The created issue (spec bug-reporting, "Sending a report"). */
@Composable
private fun Sent(phase: ReportPhase.Sent, model: ReporterViewModel) {
    val context = LocalContext.current
    Text(stringResource(R.string.report_sent, phase.number), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        TextButton(onClick = model::close) { Text(stringResource(R.string.report_done)) }
        Button(onClick = { openPage(context, phase.url) }) { Text(stringResource(R.string.report_open_issue)) }
    }
}

/** Why the report was not sent, with the draft kept and a retry (spec "A failed send keeps the draft"). */
@Composable
private fun Failed(reason: ReportFailure, model: ReporterViewModel) {
    Text(stringResource(reason.message), style = MaterialTheme.typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing)) {
        TextButton(onClick = model::back) { Text(stringResource(R.string.report_back)) }
        Button(onClick = model::confirm) { Text(stringResource(R.string.report_retry)) }
    }
}

private val ReportFailure.message: Int
    get() = when (this) {
        ReportFailure.OFFLINE -> R.string.report_failed_offline
        ReportFailure.REFUSED -> R.string.report_failed_refused
        ReportFailure.ISSUES_DISABLED -> R.string.report_failed_disabled
        ReportFailure.UNREACHABLE -> R.string.report_failed_unreachable
        ReportFailure.SIGN_IN_DENIED -> R.string.report_failed_denied
        ReportFailure.CODE_EXPIRED -> R.string.report_failed_expired
        ReportFailure.SIGN_IN_REFUSED -> R.string.report_failed_sign_in_refused
        ReportFailure.SIGN_IN_AGAIN -> R.string.report_failed_sign_in_again
    }

/** Opens [address] in the browser; without one, the code and the address on screen are still there. */
private fun openPage(context: Context, address: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (ignored: ActivityNotFoundException) {
        // No browser: the page stays to be opened by hand.
    }
}

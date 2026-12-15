package io.github.tycho991.kombu.ui.household

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.chores.ChoreTagLink
import io.github.tycho991.kombu.data.tasks.Chore
import io.github.tycho991.kombu.tags.NfcAvailability
import io.github.tycho991.kombu.tags.QrCodes
import io.github.tycho991.kombu.tags.TagWriteResult
import io.github.tycho991.kombu.tags.TagWriter
import io.github.tycho991.kombu.tags.qrImage
import io.github.tycho991.kombu.tags.shareImage
import io.github.tycho991.kombu.tags.storeForSharing
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.joined
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** What the tag sheet shows. */
private enum class TagMode { CHOOSE, WRITE, QR }

/** The share of the sheet's width that the QR code takes. */
private const val QR_WIDTH = 0.8f

/** How much larger than its cell a dark module is drawn, in pixels, so that no seams show between dark modules. */
private const val SEAM = 0.5f

/** How often the write sheet looks again whether NFC was turned on, in milliseconds. */
private const val NFC_CHECK_MILLIS = 1_000L

/**
 * The sheet that makes a tag for [target] (design D4 of chores-by-tag): it offers to write an NFC tag, only when the
 * phone has NFC, and to show the QR code, then writes through [writer] or shows the code to share.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagSheet(target: TagTarget, writer: TagWriter, onDismiss: () -> Unit) {
    var mode by rememberSaveable(target) { mutableStateOf(TagMode.CHOOSE) }
    val nfc = remember(writer) { writer.availability() != NfcAvailability.NONE }
    BusyWhile()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.tag_title, target.name), style = MaterialTheme.typography.titleLarge)
            when (mode) {
                TagMode.CHOOSE -> {
                    val explain = when (target.link) {
                        is ChoreTagLink.Chore -> R.string.tag_explain_chore
                        is ChoreTagLink.Room -> R.string.tag_explain_room
                    }
                    Text(stringResource(explain))
                    if (nfc) {
                        Button(onClick = { mode = TagMode.WRITE }) { Text(stringResource(R.string.tag_write_nfc)) }
                    }
                    OutlinedButton(onClick = { mode = TagMode.QR }) { Text(stringResource(R.string.tag_show_qr)) }
                }

                TagMode.WRITE -> TagWriting(target.link.text, writer)

                TagMode.QR -> TagQr(target)
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.tag_close)) }
        }
    }
}

/**
 * Writes [link] to each tag held to the phone while the sheet is open and Kombu is in front (spec chore-tags, "Writing
 * an NFC tag"), and says what became of the last one. With NFC turned off it offers the system setting. While Kombu
 * is in front it checks the NFC state each second, because turning NFC on or off in the quick settings does not pause
 * Kombu (design D4 of tag-scan-keeps-screens). One effect owns writing: it reads the state on resume and on each
 * check, starts or stops writing when the state changes and stops on pause, so a state changed while Kombu was away
 * starts writing once. NFC seen off forgets the last outcome, so writing starts afresh with the hint to hold a tag,
 * and a result that arrives after that is dropped.
 */
@Composable
private fun TagWriting(link: String, writer: TagWriter) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var availability by remember(writer) { mutableStateOf(writer.availability()) }
    var outcome by remember(writer, link) { mutableStateOf<TagWriteResult?>(null) }
    // Counts up each time NFC is seen off, across pauses, so that a result posted after that is dropped.
    val session = remember(writer, link) { intArrayOf(0) }
    LifecycleResumeEffect(writer, link, activity) {
        var writing: Activity? = null
        fun check() {
            availability = writer.availability()
            if (availability != NfcAvailability.ON) {
                outcome = null
                session[0]++
            }
            val wanted = activity?.takeIf { availability == NfcAvailability.ON }
            if (wanted == writing) return
            writing?.let(writer::stop)
            wanted?.let {
                val current = session[0]
                writer.start(it, link) { result -> if (session[0] == current) outcome = result }
            }
            writing = wanted
        }
        // Read afresh, and show it at once: the state may have changed while Kombu was in the background.
        check()
        val checks = scope.launch {
            while (true) {
                delay(NFC_CHECK_MILLIS)
                check()
            }
        }
        onPauseOrDispose {
            checks.cancel()
            // The session stays: a tag written just before the pause still reports, as the sheet keeps its outcome.
            writing?.let(writer::stop)
        }
    }
    if (availability == NfcAvailability.OFF) {
        Text(stringResource(R.string.tag_nfc_off))
        Button(
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                }
            },
        ) { Text(stringResource(R.string.tag_nfc_settings)) }
    } else {
        Text(stringResource(writeMessage(outcome)))
    }
}

/** What the write sheet says after [outcome], or before the first tag when it is `null`. */
private fun writeMessage(outcome: TagWriteResult?): Int = when (outcome) {
    null -> R.string.tag_hold
    TagWriteResult.WRITTEN -> R.string.tag_written
    TagWriteResult.READ_ONLY -> R.string.tag_read_only
    TagWriteResult.TOO_SMALL -> R.string.tag_too_small
    TagWriteResult.NOT_NDEF -> R.string.tag_not_ndef
    TagWriteResult.LOST -> R.string.tag_lost
}

/**
 * The QR code of [target] with its name below and the offer to share it as an image (spec chore-tags, "QR code of a
 * tag"). The code is drawn black on white also in the dark theme, so that cameras read it. A link too long for a code
 * gets a message instead, and nothing to share.
 */
@Composable
private fun TagQr(target: TagTarget) {
    val modules = remember(target.link) { QrCodes.modules(target.link.text) }
    if (modules == null) {
        Text(stringResource(R.string.tag_qr_too_long), color = MaterialTheme.colorScheme.error)
        return
    }
    val description = stringResource(R.string.tag_qr_description, target.name)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by remember(target.link) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier.fillMaxWidth(QR_WIDTH).aspectRatio(1f).semantics { contentDescription = description },
        ) {
            drawRect(Color.White)
            val cell = size.width / (modules.size + 2 * QrCodes.QUIET)
            for (y in 0 until modules.size) {
                for (x in 0 until modules.size) {
                    if (modules[x, y]) {
                        val corner = Offset((x + QrCodes.QUIET) * cell, (y + QrCodes.QUIET) * cell)
                        drawRect(Color.Black, topLeft = corner, size = Size(cell + SEAM, cell + SEAM))
                    }
                }
            }
        }
        Text(target.name, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    }
    Button(
        onClick = {
            failed = false
            scope.launch {
                failed = !share(context, target)
            }
        },
    ) { Text(stringResource(R.string.tag_share)) }
    if (failed) Text(stringResource(R.string.tag_share_failed), color = MaterialTheme.colorScheme.error)
}

/** Stores the QR image of [target] and opens the share sheet; `false` when the image could not be stored or shared. */
private suspend fun share(context: Context, target: TagTarget): Boolean = try {
    val link = target.link.text
    val uri = withContext(Dispatchers.IO) { storeForSharing(context, link, qrImage(link, target.name)) }
    context.startActivity(shareImage(uri))
    true
} catch (_: IOException) {
    false
} catch (_: ActivityNotFoundException) {
    false
}

/**
 * Asks whether to tick off the [chore] of a scanned tag (spec chore-tags, "Scanning a chore's tag"), with what its row
 * says about it on [today].
 */
@Composable
internal fun ScanQuestion(chore: Chore, today: LocalDate, onDone: () -> Unit, onCancel: () -> Unit) {
    BusyWhile()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.tag_question, chore.name)) },
        text = { Text(joined(choreDetails(chore, today))) },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.tag_question_done)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.household_cancel)) } },
    )
}

package io.github.tycho991.kombu.tags

import android.app.Activity
import android.content.Context
import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Handler
import android.os.Looper
import java.io.IOException

/**
 * Writes links through the platform's NFC reader mode (design D4 of chores-by-tag): while it is on, Android hands each
 * tag to Kombu on a binder thread instead of dispatching it, so that a Kombu tag held to the phone to write it is not
 * ticked off. Each tag gets one NDEF message with one URI record.
 */
class NfcTagWriter(context: Context) : TagWriter {
    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())

    override fun availability(): NfcAvailability = when {
        adapter == null -> NfcAvailability.NONE
        !adapter.isEnabled -> NfcAvailability.OFF
        else -> NfcAvailability.ON
    }

    override fun start(activity: Activity, link: String, onResult: (TagWriteResult) -> Unit) {
        val message = NdefMessage(NdefRecord.createUri(link))
        adapter?.enableReaderMode(
            activity,
            { tag -> write(tag, message).let { result -> main.post { onResult(result) } } },
            FLAGS,
            null,
        )
    }

    override fun stop(activity: Activity) {
        adapter?.disableReaderMode(activity)
    }

    private companion object {
        const val FLAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
    }
}

/** Writes [message] to [tag], formatting an empty tag first. Runs off the main thread: it talks to the tag. */
private fun write(tag: Tag, message: NdefMessage): TagWriteResult {
    val ndef = Ndef.get(tag)
    val formatable = NdefFormatable.get(tag)
    return when {
        ndef != null -> talk(ndef::close) {
            ndef.connect()
            when {
                !ndef.isWritable -> TagWriteResult.READ_ONLY

                ndef.maxSize < message.byteArrayLength -> TagWriteResult.TOO_SMALL

                else -> {
                    ndef.writeNdefMessage(message)
                    TagWriteResult.WRITTEN
                }
            }
        }

        formatable != null -> talk(formatable::close) {
            formatable.connect()
            formatable.format(message)
            TagWriteResult.WRITTEN
        }

        else -> TagWriteResult.NOT_NDEF
    }
}

/**
 * Runs [block] on a connected tag and closes it. A broken connection counts as a lost tag, and so does a tag object
 * Android no longer accepts, which throws [SecurityException] or [IllegalStateException]: the result must reach the
 * sheet, because an exception on the reader thread is dropped silently.
 */
private inline fun talk(close: () -> Unit, block: () -> TagWriteResult): TagWriteResult = try {
    block()
} catch (_: IOException) {
    TagWriteResult.LOST
} catch (_: SecurityException) {
    TagWriteResult.LOST
} catch (_: IllegalStateException) {
    TagWriteResult.LOST
} catch (_: FormatException) {
    TagWriteResult.NOT_NDEF
} finally {
    runCatching(close)
}

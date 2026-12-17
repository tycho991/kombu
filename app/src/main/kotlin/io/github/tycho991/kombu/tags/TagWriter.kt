package io.github.tycho991.kombu.tags

import android.app.Activity

/** Whether the phone can write NFC tags now (spec chore-tags, "Phones without NFC"). */
enum class NfcAvailability {
    /** The phone has no NFC. */
    NONE,

    /** The phone has NFC, but it is turned off. */
    OFF,

    /** NFC is on. */
    ON,
}

/** What became of writing a link to a tag held to the phone (design D4 of chores-by-tag). */
enum class TagWriteResult {
    WRITTEN,

    /** The tag is locked. */
    READ_ONLY,

    /** The link does not fit on the tag. */
    TOO_SMALL,

    /** The tag can hold no NDEF message. */
    NOT_NDEF,

    /** The tag was taken away before the link was written. */
    LOST,
}

/**
 * Writes a link to the NFC tags held to the phone (design D4 of chores-by-tag). It hides `NfcAdapter`, so that the
 * write sheet is tested with a fake.
 */
interface TagWriter {
    /** Whether NFC is there and on, asked anew each time, since the user may turn it on or off meanwhile. */
    fun availability(): NfcAvailability

    /**
     * Writes [link] to each tag held to the phone while [activity] is in front, until [stop], and reports each
     * outcome to [onResult] on the main thread. While it writes, a Kombu tag held to the phone is not scanned.
     */
    fun start(activity: Activity, link: String, onResult: (TagWriteResult) -> Unit)

    /** Stops writing. */
    fun stop(activity: Activity)
}

/** A writer for a phone without NFC, as in tests that do not need one. */
object NoTagWriter : TagWriter {
    override fun availability(): NfcAvailability = NfcAvailability.NONE

    override fun start(activity: Activity, link: String, onResult: (TagWriteResult) -> Unit) = Unit

    override fun stop(activity: Activity) = Unit
}

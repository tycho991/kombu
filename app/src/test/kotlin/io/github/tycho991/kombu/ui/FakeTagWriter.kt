package io.github.tycho991.kombu.ui

import android.app.Activity
import io.github.tycho991.kombu.tags.NfcAvailability
import io.github.tycho991.kombu.tags.TagWriteResult
import io.github.tycho991.kombu.tags.TagWriter

/** The NFC of a pretend phone: tests set [availability] and hold tags to it with [hold]. */
class FakeTagWriter : TagWriter {
    var availability: NfcAvailability = NfcAvailability.ON

    /** The link being written, `null` while the writer is stopped. */
    var writing: String? = null
        private set

    /** How often writing was started. */
    var starts: Int = 0
        private set

    private var onResult: ((TagWriteResult) -> Unit)? = null

    /** The callback of the last start, kept after [stop] for [answerLate]. */
    private var lastOnResult: ((TagWriteResult) -> Unit)? = null

    override fun availability(): NfcAvailability = availability

    override fun start(activity: Activity, link: String, onResult: (TagWriteResult) -> Unit) {
        starts++
        writing = link
        this.onResult = onResult
        lastOnResult = onResult
    }

    override fun stop(activity: Activity) {
        writing = null
        onResult = null
    }

    /**
     * Reports [result] to the last start's callback, also after [stop], as the real writer does for a tag whose
     * writing was still under way when writing stopped; call it on the main thread.
     */
    fun answerLate(result: TagWriteResult) {
        checkNotNull(lastOnResult) { "Never started" }(result)
    }

    /** Holds a tag to the phone with [result] as what writing it gives; call it on the main thread. */
    fun hold(result: TagWriteResult) {
        checkNotNull(onResult) { "Not writing" }(result)
    }
}

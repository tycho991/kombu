package io.github.tycho991.kombu.ui.navigation

import android.content.Intent
import android.nfc.NfcAdapter
import io.github.tycho991.kombu.chores.ChoreTagLink
import io.github.tycho991.kombu.recipeimport.SharedLink
import io.github.tycho991.kombu.timers.AndroidTimerSystem

/** A way into the app from outside: a timer notification, text or a link shared from another app, or a scanned tag. */
sealed interface AppLink {
    /** A timer notification opens cooking mode for [localId] at [step] (from 1), design D6 of cooking-mode. */
    data class Cooking(val localId: Long, val step: Int) : AppLink

    /** Text shared from another app opens the editor with a draft of it (design D5 of recipe-share-import). */
    data class Import(val text: String) : AppLink

    /** A link shared from another app, such as a browser, starts the link import (design D2 of recipe-from-link). */
    data class ImportLink(val url: String) : AppLink

    /**
     * A scanned NFC tag or QR code of the chore whose task has [uid] ticks it off (spec chore-tags, design D2 of
     * chores-by-tag).
     */
    data class ChoreTag(val uid: String) : AppLink

    /** A scanned NFC tag or QR code of the room [name] opens that room in the household area. */
    data class RoomTag(val name: String) : AppLink

    /** A scanned link of the Kombu scheme that Kombu cannot read, for example from a newer version. */
    data object UnknownTag : AppLink

    /** Reads links from intents. */
    companion object {
        /**
         * The longest shared text Kombu takes; longer text is cut. A recipe card is about 3,000 characters, and the
         * text travels in the back stack's saved state, which must stay small.
         */
        const val MAX_SHARED_LENGTH = 20_000
    }
}

/** The link this intent carries, or `null` for an ordinary start of the app or a blank share. */
fun Intent.appLink(): AppLink? = when (action) {
    Intent.ACTION_SEND -> sharedText()
    Intent.ACTION_VIEW, NfcAdapter.ACTION_NDEF_DISCOVERED -> tag()
    else -> cooking()
}

/** The tag link an NFC tag or the system camera opens, by its address; `null` for another scheme. */
private fun Intent.tag(): AppLink? = dataString?.takeIf(ChoreTagLink::isKombu)?.let { link ->
    when (val parsed = ChoreTagLink.parse(link)) {
        is ChoreTagLink.Chore -> AppLink.ChoreTag(parsed.uid)
        is ChoreTagLink.Room -> AppLink.RoomTag(parsed.name)
        null -> AppLink.UnknownTag
    }
}

/** A shared link by the rule of [SharedLink], or else shared text for the card reader. */
private fun Intent.sharedText(): AppLink? = getStringExtra(Intent.EXTRA_TEXT)
    ?.takeIf(String::isNotBlank)
    ?.let { text ->
        SharedLink.find(text)?.takeIf { it.length <= AppLink.MAX_SHARED_LENGTH }?.let(AppLink::ImportLink)
            ?: AppLink.Import(text.take(AppLink.MAX_SHARED_LENGTH))
    }

private fun Intent.cooking(): AppLink? {
    val localId = getLongExtra(AndroidTimerSystem.EXTRA_LOCAL_ID, NONE)
    val step = getIntExtra(AndroidTimerSystem.EXTRA_STEP, NONE.toInt())
    return if (localId > 0 && step > 0) AppLink.Cooking(localId, step) else null
}

private const val NONE = -1L

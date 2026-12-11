package io.github.tycho991.kombu.tags

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.tycho991.kombu.MainActivity
import io.github.tycho991.kombu.chores.ChoreTagLink

/**
 * Receives scanned Kombu NFC tags and hands their link on to [MainActivity] (design D2 of chores-by-tag). From
 * Android 17, the NFC service dispatches tags only to activities protected by `DISPATCH_NFC_MESSAGE`, which only the
 * NFC service holds; that protection cannot be on [MainActivity], which the launcher and other apps start. This
 * activity shows nothing and ends at once.
 */
class NfcTagActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent?.dataString
        if (link != null && ChoreTagLink.isKombu(link)) {
            // Only the link goes on, not the tag or its other records.
            startActivity(Intent(intent.action, intent.data, this, MainActivity::class.java))
        }
        finish()
    }
}

package io.github.tycho991.kombu.tags

import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import io.github.tycho991.kombu.MainActivity
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.appLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Task 2.2 of chores-by-tag: scanned NFC tags and links opened by the camera reach Kombu as tag links (spec
 * chore-tags, design D2 and D5).
 */
@RunWith(RobolectricTestRunner::class)
class TagIntentTest {
    private fun intent(action: String, link: String) = Intent(action, Uri.parse(link))

    @Test
    fun aScannedNfcTagOfAChoreIsAChoreTag() {
        val link = ChoreTagLink.Chore("8c1b6a3e-2f4d").text

        assertEquals(AppLink.ChoreTag("8c1b6a3e-2f4d"), intent(NfcAdapter.ACTION_NDEF_DISCOVERED, link).appLink())
    }

    @Test
    fun aLinkOpenedByTheCameraIsARoomTag() {
        val link = ChoreTagLink.Room("Küche").text

        assertEquals(AppLink.RoomTag("Küche"), intent(Intent.ACTION_VIEW, link).appLink())
    }

    @Test
    fun aKombuLinkThatCannotBeReadIsAnUnknownTag() {
        assertEquals(AppLink.UnknownTag, intent(NfcAdapter.ACTION_NDEF_DISCOVERED, "kombu://shelf/3").appLink())
        assertEquals(AppLink.UnknownTag, intent(Intent.ACTION_VIEW, "kombu://chore/%zz").appLink())
    }

    @Test
    fun linksOfOtherSchemesAreNoTags() {
        assertNull(intent(NfcAdapter.ACTION_NDEF_DISCOVERED, "https://example.org/chore/abc").appLink())
        assertNull(Intent(Intent.ACTION_VIEW).appLink())
    }

    @Test
    fun kombuLinksOpenKombuFromATagAndFromTheCamera() {
        val packages = RuntimeEnvironment.getApplication().packageManager
        listOf(NfcAdapter.ACTION_NDEF_DISCOVERED, Intent.ACTION_VIEW).forEach { action ->
            val found = packages.queryIntentActivities(
                intent(action, "kombu://chore/abc").addCategory(Intent.CATEGORY_DEFAULT),
                0,
            )

            assertEquals(action, listOf(MainActivity::class.java.name), found.map { it.activityInfo.name })
        }
    }
}

package io.github.tycho991.kombu.tags

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import io.github.tycho991.kombu.chores.ChoreTagLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 5.3 of chores-by-tag: the drawn QR code reads back as the tag's link (spec chore-tags, "QR code of a tag"). */
class QrCodesTest {
    private fun decode(link: String, scale: Int): String {
        val modules = checkNotNull(QrCodes.modules(link))
        val side = QrCodes.side(modules, scale)
        val source = RGBLuminanceSource(side, side, QrCodes.pixels(modules, scale))
        val hints = mapOf(DecodeHintType.PURE_BARCODE to true, DecodeHintType.CHARACTER_SET to "UTF-8")
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    }

    @Test
    fun aChoreLinkWithALongUidReadsBack() {
        val link = ChoreTagLink.Chore("040000008200E00074C5B7101A82E008-0123456789abcdef@example.org").text

        assertEquals(link, decode(link, scale = 4))
    }

    @Test
    fun aRoomLinkWithUmlautsAndSpacesReadsBack() {
        val link = ChoreTagLink.Room("Kinderzimmer Süd & Flur").text

        assertEquals(link, decode(link, scale = 1))
        assertEquals(ChoreTagLink.Room("Kinderzimmer Süd & Flur"), ChoreTagLink.parse(decode(link, scale = 3)))
    }

    /** Task 3.3 of tag-scan-keeps-screens: a link too long for a code gives none instead of an exception. */
    @Test
    fun aLinkTooLongForACodeGivesNone() {
        val link = ChoreTagLink.Room("Küche".repeat(SHORT_ENOUGH)).text
        val tooLong = ChoreTagLink.Room("Küche".repeat(TOO_MANY)).text

        assertTrue(QrCodes.modules(link) != null)
        assertNull(QrCodes.modules(tooLong))
    }

    @Test
    fun theCodeIsBlackOnWhiteWithAQuietZone() {
        val modules = checkNotNull(QrCodes.modules("kombu://chore/test"))
        val scale = 2
        val side = QrCodes.side(modules, scale)
        val pixels = QrCodes.pixels(modules, scale)

        assertEquals((modules.size + 2 * QrCodes.QUIET) * scale, side)
        assertEquals(setOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), pixels.toSet())
        val quiet = QrCodes.QUIET * scale
        assertTrue((0 until side).all { pixels[it] == 0xFFFFFFFF.toInt() && pixels[(quiet - 1) * side + it] == -1 })
        // The finder pattern starts with a dark module right after the quiet zone.
        assertEquals(0xFF000000.toInt(), pixels[quiet * side + quiet])
    }

    @Test
    fun eachLinkGetsAnImageFileOfItsOwn() {
        val kitchen = fileKey(ChoreTagLink.Room("Kitchen").text)

        assertEquals(kitchen, fileKey(ChoreTagLink.Room("Kitchen").text))
        assertTrue(kitchen != fileKey(ChoreTagLink.Room("Bath").text))
        assertTrue(kitchen.matches(Regex("[0-9a-f]{16}")))
    }

    private companion object {
        /** Repetitions of a room name that still fit a code. */
        const val SHORT_ENOUGH = 20

        /** Repetitions whose escaped link is longer than a code at level M holds. */
        const val TOO_MANY = 300
    }
}

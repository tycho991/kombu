package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Task 2.1 of chores-by-tag: links of chores and rooms (spec chore-tags, "Links of chores and rooms", design D1). */
class ChoreTagLinkTest {
    private fun roundTrip(link: ChoreTagLink) = assertEquals(link, ChoreTagLink.parse(link.text))

    @Test
    fun `a chore link names the chore by its uid only`() {
        val link = ChoreTagLink.Chore("8c1b6a3e-2f4d-4e0a-9b7c-1d2e3f4a5b6c")

        assertEquals("kombu://chore/8c1b6a3e-2f4d-4e0a-9b7c-1d2e3f4a5b6c", link.text)
        roundTrip(link)
    }

    @Test
    fun `a room link names the room and encodes spaces, umlauts and slashes`() {
        val link = ChoreTagLink.Room("Küche / Flur")

        assertEquals("kombu://room/K%C3%BCche%20%2F%20Flur", link.text)
        roundTrip(link)
    }

    @Test
    fun `uids with a plus, an at sign and a long tail survive`() {
        roundTrip(ChoreTagLink.Chore("a+b@example.org"))
        roundTrip(ChoreTagLink.Chore("x".repeat(200)))
        roundTrip(ChoreTagLink.Room("Bad (oben) & Gäste-WC"))
    }

    @Test
    fun `a plus in a read link stays a plus`() {
        assertEquals(ChoreTagLink.Chore("a+b"), ChoreTagLink.parse("kombu://chore/a+b"))
    }

    @Test
    fun `the scheme and the kind are read in any case`() {
        assertEquals(ChoreTagLink.Room("Bad"), ChoreTagLink.parse("KOMBU://Room/Bad"))
    }

    @Test
    fun `other links are not read`() {
        listOf(
            "https://chore/abc",
            "kombu://task/abc",
            "kombu://chore",
            "kombu://chore/",
            "kombu://chore/a/b",
            "kombu://chore/a?b",
            "kombu://chore/a#b",
            "kombu://chore/a b",
            "kombu://chore/%2",
            "kombu://chore/%zz",
            "kombu://room/a%+4b",
            "kombu://room/a%-0b",
            "kombu://chore/%C3",
            "kombu://room/%20",
            "kombu:chore/abc",
            "",
        ).forEach { assertNull(ChoreTagLink.parse(it), it) }
    }

    @Test
    fun `kombu links are recognized even when they cannot be read`() {
        assertTrue(ChoreTagLink.isKombu("kombu://task/abc"))
        assertTrue(ChoreTagLink.isKombu("Kombu:x"))
        assertFalse(ChoreTagLink.isKombu("https://example.org"))
    }
}

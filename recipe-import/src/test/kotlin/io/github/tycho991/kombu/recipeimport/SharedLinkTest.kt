package io.github.tycho991.kombu.recipeimport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Task 1.1 of recipe-from-link: spec recipe-import "Shared link", design D2. The addresses are invented. */
class SharedLinkTest {
    private val link = "https://example.org/rezepte/linsensuppe"

    @Test
    fun `only a link counts as a link`() {
        assertEquals(link, SharedLink.find(link))
        assertEquals(link, SharedLink.find("  \n$link\n "))
    }

    @Test
    fun `a title and a link count as a link`() {
        assertEquals(link, SharedLink.find("Linsensuppe – Beispielseite\n$link"))
        assertEquals(link, SharedLink.find("$link\r\n\r\nLinsensuppe – Beispielseite"))
    }

    @Test
    fun `a recipe card with a link in its notes is not a link`() {
        val card = """
            Linsensuppe

            ZUTATEN
            • 200 g Linsen

            SCHRITTE
            1. Kochen.

            NOTIZEN
            Nach $link
        """.trimIndent()

        assertNull(SharedLink.find(card))
    }

    @ParameterizedTest
    @ValueSource(strings = [".", ",", "!", "?", ";", ":", ")", "\"", "”", ").", "»"])
    fun `trailing punctuation is removed`(punctuation: String) {
        assertEquals(link, SharedLink.find("$link$punctuation"))
    }

    @Test
    fun `quotes and brackets around a link are removed`() {
        assertEquals(link, SharedLink.find("<$link>"))
        assertEquals(link, SharedLink.find("„Linsensuppe“\n($link)"))
    }

    @Test
    fun `a bracket that belongs to the address is kept`() {
        val withBrackets = "https://example.org/wiki/Suppe_(Gericht)"

        assertEquals(withBrackets, SharedLink.find(withBrackets))
    }

    @Test
    fun `http and https are links in any letter case`() {
        assertEquals("http://example.org/rezept", SharedLink.find("http://example.org/rezept"))
        assertEquals("HTTPS://example.org/rezept", SharedLink.find("HTTPS://example.org/rezept"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "ftp://example.org/rezept",
            "file:///sdcard/rezept.html",
            "mailto:koch@example.org",
            "javascript:alert(1)",
            "example.org/rezept",
            "https://",
            "https:///pfad",
            "https://exa mple.org",
            "https:///pfad/",
        ],
    )
    fun `other schemes and broken addresses are refused`(text: String) {
        assertNull(SharedLink.find(text))
    }

    @Test
    fun `three lines are refused`() {
        assertNull(SharedLink.find("Linsensuppe\nBeispielseite\n$link"))
    }

    @Test
    fun `two links are refused`() {
        assertNull(SharedLink.find("$link\nhttps://example.org/rezepte/erbsensuppe"))
        assertNull(SharedLink.find("Siehe https://example.org/a\n$link"))
    }

    @Test
    fun `a line with a link and more text is not a link`() {
        assertNull(SharedLink.find("Probier mal $link"))
        assertNull(SharedLink.find("Linsensuppe"))
        assertNull(SharedLink.find("   "))
    }

    @Test
    fun `alone accepts a single address only`() {
        assertEquals(link, SharedLink.alone("  $link "))
        assertEquals(link, SharedLink.alone("$link."))
        assertNull(SharedLink.alone("Linsensuppe\n$link"))
        assertNull(SharedLink.alone("Probier mal $link"))
        assertNull(SharedLink.alone("Linsensuppe"))
    }

    @Test
    fun `links browsers share with umlauts, underscores or unescaped query characters are links`() {
        assertEquals("https://bücher.example/rezept", SharedLink.find("https://bücher.example/rezept"))
        assertEquals("https://mein_blog.example.org/suppe", SharedLink.find("https://mein_blog.example.org/suppe"))
        val query = "https://example.org/suche?tags[]=suppe"
        assertEquals(query, SharedLink.alone(query))
        assertEquals("https://example.org/a?b=c|d", SharedLink.find("Suppe\nhttps://example.org/a?b=c|d"))
    }

    @Test
    fun `a broken escape is left to the page client`() {
        assertEquals("https://example.org/%zz", SharedLink.find("https://example.org/%zz"))
    }
}

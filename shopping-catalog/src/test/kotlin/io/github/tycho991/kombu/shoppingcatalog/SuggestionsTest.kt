package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Task 1.3 of shopping-suggestions: ranking the suggestions of the input field (design D4). */
class SuggestionsTest {
    private val catalog = fixture()
    private val german = ShoppingCatalog.load(CatalogLanguage.GERMAN)

    private fun past(name: String, completedAt: Long?) = PastItem(name, completedAt)

    @Test
    fun `History first`() {
        val history = listOf(past("Mehl", WEEK_AGO), past("Milch", YESTERDAY))
        val suggestions = Suggestions.rank("m", history, emptyList(), german)
        assertEquals(listOf("Milch", "Mehl"), suggestions.take(2))
        assertTrue("Mais" in suggestions && "Mango" in suggestions) { "$suggestions" }
        assertEquals(Suggestions.LIMIT, suggestions.size)
        val fromCatalog = suggestions.drop(2)
        assertEquals(fromCatalog.sortedWith(java.text.Collator.getInstance(java.util.Locale.GERMAN)), fromCatalog)
    }

    @Test
    fun `Open items are not suggested`() {
        val history = listOf(past("Milch", YESTERDAY))
        val suggestions = Suggestions.rank("mi", history, listOf("milch"), catalog)
        assertTrue("Milch" !in suggestions) { "$suggestions" }
    }

    @Test
    fun `A word of the name`() {
        val history = listOf(past("Griechischer Joghurt", YESTERDAY), past("Jogginghose", null))
        assertEquals(listOf("Griechischer Joghurt"), Suggestions.rank("jo", history.take(1), emptyList(), catalog))
        assertEquals(listOf("Griechischer Joghurt", "Jogginghose"), Suggestions.rank(" JO", history, emptyList(), null))
    }

    @Test
    fun `Recently bought before typing`() {
        val history = listOf(past("Butter", WEEK_AGO), past("Brot", YESTERDAY), past("Milch", YESTERDAY - 1))
        assertEquals(listOf("Brot", "Butter"), Suggestions.rank("", history, listOf("Milch"), catalog))
        assertEquals(listOf("Brot", "Butter"), Suggestions.rank("  ", history, listOf("Milch"), catalog))
    }

    @Test
    fun `items without completion time come after the others`() {
        val history = listOf(past("Mais", null), past("Mehl", WEEK_AGO))
        assertEquals(listOf("Mehl", "Mais"), Suggestions.rank("m", history, emptyList(), null))
    }

    @Test
    fun `each name appears once, also between the history and the catalog`() {
        val history = listOf(past("Apfel", YESTERDAY), past("apfel", WEEK_AGO), past("MEHL", WEEK_AGO))
        assertEquals(listOf("Apfel"), Suggestions.rank("ap", history, emptyList(), catalog))
        assertEquals(listOf("MEHL", "Milch"), Suggestions.rank("m", history, listOf("Mais"), catalog))
    }

    @Test
    fun `a catalog item shows the spelling that matches`() {
        assertEquals(listOf("Schmand"), Suggestions.rank("schm", emptyList(), emptyList(), catalog))
        assertEquals(listOf("Saure Sahne"), Suggestions.rank("sahne", emptyList(), emptyList(), catalog))
    }

    @Test
    fun `the limit`() {
        val history = (1..20).map { past("Milch $it", it.toLong()) }
        val suggestions = Suggestions.rank("milch", history, emptyList(), catalog, limit = 3)
        assertEquals(listOf("Milch 20", "Milch 19", "Milch 18"), suggestions)
        assertEquals(Suggestions.LIMIT, Suggestions.rank("", history, emptyList(), catalog).size)
    }

    @Test
    fun `without a catalog the history alone`() {
        assertEquals(emptyList<String>(), Suggestions.rank("x", emptyList(), emptyList(), null))
    }

    private companion object {
        const val YESTERDAY = 2_000L
        const val WEEK_AGO = 1_000L
    }
}

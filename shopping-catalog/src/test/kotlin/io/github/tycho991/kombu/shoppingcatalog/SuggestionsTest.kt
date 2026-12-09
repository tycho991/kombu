package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Task 1.3 of shopping-suggestions and task 3.1 of thumb-reach-layout: ranking the suggestions of the input field
 * by the household's weights (design D6).
 */
class SuggestionsTest {
    private val catalog = fixture()
    private val german = ShoppingCatalog.load(CatalogLanguage.GERMAN)

    private fun past(name: String, weight: Double, lastBoughtAt: Long = WEEK_AGO) = PastItem(name, weight, lastBoughtAt)

    @Test
    fun `History first`() {
        val history = listOf(past("Mehl", 0.9, YESTERDAY), past("Milch", 4.2))
        val suggestions = Suggestions.rank("m", history, emptyList(), german)
        assertEquals(listOf("Milch", "Mehl"), suggestions.take(2))
        assertTrue("Mais" in suggestions && "Mango" in suggestions) { "$suggestions" }
        assertEquals(Suggestions.LIMIT, suggestions.size)
        val fromCatalog = suggestions.drop(2)
        assertEquals(fromCatalog.sortedWith(java.text.Collator.getInstance(java.util.Locale.GERMAN)), fromCatalog)
    }

    @Test
    fun `Open items are not suggested`() {
        val history = listOf(past("Milch", 5.0))
        val suggestions = Suggestions.rank("mi", history, listOf("milch"), catalog)
        assertTrue("Milch" !in suggestions) { "$suggestions" }
    }

    @Test
    fun `A word of the name`() {
        val history = listOf(past("Griechischer Joghurt", 1.0), past("Jogginghose", 0.5))
        assertEquals(listOf("Griechischer Joghurt"), Suggestions.rank("jo", history.take(1), emptyList(), catalog))
        assertEquals(listOf("Griechischer Joghurt", "Jogginghose"), Suggestions.rank(" JO", history, emptyList(), null))
    }

    @Test
    fun `Often beats once`() {
        val history = listOf(past("Brot", 1.0, YESTERDAY), past("Milch", 5.3))
        assertEquals(listOf("Milch", "Brot"), Suggestions.rank("", history, emptyList(), catalog))
    }

    @Test
    fun `Open items are left out`() {
        val history = listOf(past("Butter", 0.5), past("Brot", 1.0), past("Milch", 6.0))
        assertEquals(listOf("Brot", "Butter"), Suggestions.rank("", history, listOf("Milch"), catalog))
        assertEquals(listOf("Brot", "Butter"), Suggestions.rank("  ", history, listOf("Milch"), catalog))
    }

    @Test
    fun `of equal weight the last bought first`() {
        val history = listOf(past("Mais", 1.0, WEEK_AGO), past("Mehl", 1.0, YESTERDAY))
        assertEquals(listOf("Mehl", "Mais"), Suggestions.rank("m", history, emptyList(), null))
    }

    @Test
    fun `each name appears once, also between the history and the catalog`() {
        val history = listOf(past("Apfel", 2.0), past("apfel", 1.0), past("MEHL", 1.0))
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
        val history = (1..20).map { past("Milch $it", it.toDouble()) }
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

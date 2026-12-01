package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

/** Task 1.2 of shopping-suggestions: the real catalog files for German and English (design D2). */
class CatalogFilesTest {
    private val german = ShoppingCatalog.load(CatalogLanguage.GERMAN)
    private val english = ShoppingCatalog.load(CatalogLanguage.ENGLISH)

    @ParameterizedTest
    @EnumSource(CatalogLanguage::class)
    fun `every catalog loads with at least 200 items in all groups`(language: CatalogLanguage) {
        val catalog = ShoppingCatalog.load(language)
        assertEquals(language, catalog.language)
        assertTrue(catalog.items.size >= MIN_ITEMS) { "${catalog.items.size} items" }
        assertEquals(CatalogGroup.entries.toSet(), catalog.items.map { it.group }.toSet())
    }

    @Test
    fun `German app language`() {
        assertEquals("Kühlregal", german.groupName(checkNotNull(german.groupOf("Milch"))))
        assertEquals("Obst & Gemüse", german.groupName(checkNotNull(german.groupOf("Äpfel"))))
        assertEquals("Brot & Backwaren", german.groupName(checkNotNull(german.groupOf("Brötchen"))))
    }

    @Test
    fun `Another app language`() {
        assertEquals(CatalogLanguage.ENGLISH, CatalogLanguage.of(java.util.Locale.FRENCH))
        assertEquals("Cold shelf", english.groupName(checkNotNull(english.groupOf("milk"))))
    }

    @Test
    fun `The groups`() {
        val expected = listOf(
            "Fruit & vegetables" to "Obst & Gemüse",
            "Bread & pastries" to "Brot & Backwaren",
            "Meat & fish" to "Fleisch & Fisch",
            "Cold shelf" to "Kühlregal",
            "Staples & baking" to "Vorrat & Backen",
            "Cans & jars" to "Konserven & Gläser",
            "Spices, oil & sauces" to "Gewürze, Öl & Saucen",
            "Breakfast" to "Frühstück",
            "Sweets & snacks" to "Süßes & Knabberei",
            "Drinks" to "Getränke",
            "Frozen" to "Tiefkühl",
            "Personal care" to "Drogerie",
            "Household" to "Haushalt",
        )
        assertEquals(expected, CatalogGroup.entries.map { english.groupName(it) to german.groupName(it) })
    }

    @Test
    fun `Order of the groups and a group name in the other language`() {
        val order = GroupOrder.default
        val ranked = listOf("Tiefkühl", "Obst & Gemüse", "Kühlregal").sortedBy { order.rank(it) }
        assertEquals(listOf("Obst & Gemüse", "Kühlregal", "Tiefkühl"), ranked)
        assertTrue(checkNotNull(order.rank("Kühlregal")) < checkNotNull(order.rank("Frozen")))
        assertEquals(order.rank("Cold shelf"), order.rank("kühlregal"))
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "äpfel|PRODUCE",
            "frische Milch|COLD_SHELF",
            "Vollmilch|COLD_SHELF",
            "Griechischer Joghurt|COLD_SHELF",
            "Kokosmilch|CANS_JARS",
            "Batterien|HOUSEHOLD",
            "Erdnussbutter|BREAKFAST",
            "Spülmaschinensalz|HOUSEHOLD",
            "Mineralwasser|DRINKS",
            "Rinderhackfleisch|MEAT_FISH",
        ],
    )
    fun `German lookups`(name: String, group: CatalogGroup) {
        assertEquals(group, german.groupOf(name))
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = [
            "Milk|COLD_SHELF",
            "organic peanut butter|BREAKFAST",
            "ice cream|FROZEN",
            "black pepper|SPICES_SAUCES",
            "red peppers|PRODUCE",
            "free-range eggs|COLD_SHELF",
            "toilet paper|PERSONAL_CARE",
            "washing up liquid|HOUSEHOLD",
        ],
    )
    fun `English lookups`(name: String, group: CatalogGroup) {
        assertEquals(group, english.groupOf(name))
    }

    @Test
    fun `Unknown name`() {
        assertNull(german.groupOf("Geburtstagskarte für Oma"))
        assertNull(english.groupOf("birthday card for grandma"))
    }

    private companion object {
        const val MIN_ITEMS = 200
    }
}

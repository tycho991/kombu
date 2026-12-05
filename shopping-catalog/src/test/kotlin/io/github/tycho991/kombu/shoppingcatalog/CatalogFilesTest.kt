package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

/**
 * Task 1.2 of shopping-suggestions and task 2.2 of recipe-shopping: the real catalog files for German and English
 * (design D2 of each).
 */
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
            "Hotdogs|MEAT_FISH",
            "Hot Dogs|MEAT_FISH",
            "Hotdog-Brötchen|BAKERY",
            "Tamari Soße|SPICES_SAUCES",
            "Kreuzkümmelsamen|SPICES_SAUCES",
            "Mango Chutney|SPICES_SAUCES",
            "Cremant|DRINKS",
            "Crémant|DRINKS",
            "Packpapierrolle groß (zum Versenden)|HOUSEHOLD",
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
            "hot dogs|MEAT_FISH",
            "tamari|SPICES_SAUCES",
            "cumin seeds|SPICES_SAUCES",
            "mango chutney|SPICES_SAUCES",
            "crémant|DRINKS",
            "packing paper|HOUSEHOLD",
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

    private val marks = ItemMarks(listOf(german, english))

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        value = [
            "Salz", "schwarzer Pfeffer", "Olivenöl", "Meersalz", "Zucker", "brauner Zucker", "Essig", "Rapsöl",
            "Salz und Pfeffer", "salt", "Sea salt", "freshly ground black pepper", "olive oil", "sugar", "vinegar",
        ],
    )
    fun `Staples`(name: String) {
        assertEquals(ItemMark.PANTRY, marks.markOf(name))
    }

    @Test
    fun `Water and mineral water`() {
        assertEquals(ItemMark.LEFT_OUT, marks.markOf("lauwarmes Wasser"))
        assertEquals(ItemMark.LEFT_OUT, marks.markOf("Wasser"))
        assertEquals(ItemMark.LEFT_OUT, marks.markOf("boiling water"))
        val drinks = listOf("Mineralwasser", "sparkling water", "Sprudel", "Kokoswasser", "coconut water")
        (drinks + listOf("Rosenwasser", "rose water")).forEach { assertNull(marks.markOf(it), it) }
        assertEquals(CatalogGroup.DRINKS, german.groupOf("Mineralwasser"))
        assertEquals(CatalogGroup.DRINKS, english.groupOf("sparkling water"))
    }

    @Test
    fun `Compound words`() {
        assertNull(marks.markOf("Zuckerschoten"))
        assertNull(marks.markOf("Puderzucker"))
        assertNull(marks.markOf("Milch"))
    }

    @Test
    fun `Other language`() {
        assertEquals(CatalogLanguage.GERMAN, CatalogLanguage.of(java.util.Locale.GERMAN))
        assertEquals(ItemMark.PANTRY, marks.markOf("salt"))
        assertNull(german.markOf("salt"))
    }

    @Test
    fun `only the named staples and water are marked`() {
        val marked = (german.items + english.items).filter { it.mark != null }.map { it.name to it.mark }
        assertEquals(
            listOf(
                "Zucker" to ItemMark.PANTRY, "Salz" to ItemMark.PANTRY, "Pfeffer" to ItemMark.PANTRY,
                "Olivenöl" to ItemMark.PANTRY, "Öl" to ItemMark.PANTRY, "Essig" to ItemMark.PANTRY,
                "Wasser" to ItemMark.LEFT_OUT, "Sugar" to ItemMark.PANTRY, "Salt" to ItemMark.PANTRY,
                "Black pepper" to ItemMark.PANTRY, "Olive oil" to ItemMark.PANTRY, "Oil" to ItemMark.PANTRY,
                "Vinegar" to ItemMark.PANTRY, "Water" to ItemMark.LEFT_OUT,
            ),
            marked,
        )
    }

    private companion object {
        const val MIN_ITEMS = 200
    }
}

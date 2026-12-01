package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.Locale

/** Task 1.1 of shopping-suggestions: the file format, the load errors, matching and the group order (D1–D3). */
class ShoppingCatalogTest {
    @Nested
    inner class FileFormat {
        @Test
        fun `groups, items and spellings are read in order`() {
            val catalog = fixture()
            assertEquals(CatalogLanguage.GERMAN, catalog.language)
            assertEquals("Kühlregal", catalog.groupName(CatalogGroup.COLD_SHELF))
            assertEquals("Gewürze, Öl & Saucen", catalog.groupName(CatalogGroup.SPICES_SAUCES))
            assertEquals(CatalogItem(listOf("Äpfel", "Apfel"), CatalogGroup.PRODUCE), catalog.items.first())
            assertEquals("Äpfel", catalog.items.first().name)
            assertEquals(19, catalog.items.size)
        }

        @Test
        fun `an item needs a spelling`() {
            assertThrows<IllegalArgumentException> { CatalogItem(emptyList(), CatalogGroup.PRODUCE) }
        }
    }

    @Nested
    inner class LoadErrors {
        private fun broken(text: String): String {
            val error = assertThrows<IllegalArgumentException> { ShoppingCatalog.parse(CatalogLanguage.GERMAN, text) }
            return error.message.orEmpty()
        }

        @Test
        fun `an unknown group key`() {
            assertTrue("unknown group FRUIT" in broken(FIXTURE.replace("[PRODUCE]", "[FRUIT]")))
        }

        @Test
        fun `a missing group`() {
            assertTrue("HOUSEHOLD" in broken(FIXTURE.substringBefore("[HOUSEHOLD]")))
        }

        @Test
        fun `a group twice`() {
            assertTrue("group BAKERY twice" in broken(FIXTURE + "[BAKERY] Bäcker\nBrötchen\n"))
        }

        @Test
        fun `a group without items`() {
            assertTrue("without items: BAKERY" in broken(FIXTURE.replace("\nBrot\n", "\n")))
        }

        @Test
        fun `a spelling twice, ignoring case and separators`() {
            assertTrue("spelling milch twice" in broken(FIXTURE + "milch\n"))
            assertTrue("spelling WC Reiniger twice" in broken(FIXTURE + "WC Reiniger\n"))
        }

        @Test
        fun `an empty spelling`() {
            assertTrue("empty spelling" in broken(FIXTURE + "Quark | \n"))
            assertTrue("empty spelling" in broken(FIXTURE + "&\n"))
        }

        @Test
        fun `an item before the first group`() {
            assertTrue("Line 1: item before the first group" in broken("Milch\n$FIXTURE"))
        }

        @Test
        fun `a header without name`() {
            assertTrue("malformed group header" in broken(FIXTURE.replace("[DRINKS] Getränke", "[DRINKS]")))
        }
    }

    @Nested
    inner class Matching {
        @ParameterizedTest(name = "{0}")
        @CsvSource(
            delimiter = '|',
            value = [
                "äpfel|PRODUCE",
                "  Apfel |PRODUCE",
                "saure sahne|COLD_SHELF",
                "wc reiniger|HOUSEHOLD",
                "frische Milch|COLD_SHELF",
                "Bio-Milch|COLD_SHELF",
                "organic peanut butter|BREAKFAST",
                "Milch für den Kaffee|COLD_SHELF",
                "Vollmilch|COLD_SHELF",
                "Rinderhackfleisch|MEAT_FISH",
                "Kirschtomaten|PRODUCE",
            ],
        )
        fun `a name finds its group`(name: String, group: CatalogGroup) {
            assertEquals(group, fixture().groupOf(name))
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(value = ["Geburtstagskarte für Oma", "''", "Reis", "Speiseeis", "Leinöl"])
        fun `a name that matches nothing finds no group`(name: String) {
            assertNull(fixture().groupOf(name))
        }

        @Test
        fun `the compound rule is German only`() {
            assertEquals(CatalogGroup.COLD_SHELF, fixture(CatalogLanguage.GERMAN).groupOf("Vollmilch"))
            assertNull(fixture(CatalogLanguage.ENGLISH).groupOf("Vollmilch"))
            assertEquals(CatalogGroup.COLD_SHELF, fixture(CatalogLanguage.ENGLISH).groupOf("frische Milch"))
        }

        @Test
        fun `the item of a name`() {
            assertEquals("Hackfleisch", fixture().itemOf("Hack")?.name)
            assertNull(fixture().itemOf("Kuchen"))
        }
    }

    @Nested
    inner class Marks {
        @Test
        fun `markers are read`() {
            val items = fixture().items.associateBy { it.name }
            assertEquals(ItemMark.PANTRY, items.getValue("Öl").mark)
            assertEquals(ItemMark.LEFT_OUT, items.getValue("Wasser").mark)
            assertNull(items.getValue("Sprudelwasser").mark)
            assertEquals(listOf("Öl"), items.getValue("Öl").spellings)
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(value = ["*", "-", "*   ", "- |"])
        fun `a marker without spellings is a load error`(line: String) {
            val text = FIXTURE.replace("\nHonig\n", "\nHonig\n$line\n")
            val error = assertThrows<IllegalArgumentException> { ShoppingCatalog.parse(CatalogLanguage.GERMAN, text) }
            assertTrue("Line" in error.message.orEmpty(), error.message)
        }

        @Test
        fun `a marker needs a space, otherwise it is part of the spelling`() {
            val text = FIXTURE.replace("\nHonig\n", "\nHonig\n-Honigmelone\n")
            val catalog = ShoppingCatalog.parse(CatalogLanguage.GERMAN, text)
            assertNull(catalog.items.single { it.name == "-Honigmelone" }.mark)
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(
            delimiter = '|',
            value = [
                "Öl|PANTRY",
                "  öl |PANTRY",
                "kaltgepresstes Öl|PANTRY",
                "Wasser|LEFT_OUT",
                "lauwarmes Wasser|LEFT_OUT",
            ],
        )
        fun `the whole name or one of its ends`(name: String, mark: ItemMark) {
            assertEquals(mark, fixture().markOf(name))
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(value = ["Sprudelwasser", "ätherisches Öl", "Leinöl", "Öl zum Braten", "Milch", "Reis", "''"])
        fun `unmarked items, earlier words and compounds give no mark`(name: String) {
            assertNull(fixture().markOf(name))
        }

        @Test
        fun `marks across languages`() {
            val english = ShoppingCatalog.parse(
                CatalogLanguage.ENGLISH,
                FIXTURE.replace("* Öl", "* Salt").replace("- Wasser", "- Water"),
            )
            val marks = ItemMarks(listOf(fixture(), english))
            assertEquals(ItemMark.PANTRY, marks.markOf("salt"))
            assertEquals(ItemMark.PANTRY, marks.markOf("Öl"))
            assertEquals(ItemMark.LEFT_OUT, marks.markOf("boiling water"))
            assertNull(marks.markOf("Sprudelwasser"))
            assertNull(ItemMarks(emptyList()).markOf("Öl"))
        }
    }

    @Nested
    inner class Languages {
        @ParameterizedTest(name = "{0}")
        @CsvSource(value = ["de,GERMAN", "de-AT,GERMAN", "de-CH,GERMAN", "en,ENGLISH", "en-GB,ENGLISH", "fr,ENGLISH"])
        fun `the app language chooses the catalog`(tag: String, language: CatalogLanguage) {
            assertEquals(language, CatalogLanguage.of(Locale.forLanguageTag(tag)))
        }
    }

    @Nested
    inner class Order {
        private val englishText = FIXTURE
            .replace("[FROZEN] Tiefkühl", "[FROZEN] Frozen")
            .replace("[COLD_SHELF] Kühlregal", "[COLD_SHELF] Cold")
        private val english = ShoppingCatalog.parse(CatalogLanguage.ENGLISH, englishText)
        private val order = GroupOrder(listOf(fixture(), english))

        @Test
        fun `groups rank in store order`() {
            val ranked = listOf("Tiefkühl", "Obst & Gemüse", "Kühlregal").sortedBy { order.rank(it) }
            assertEquals(listOf("Obst & Gemüse", "Kühlregal", "Tiefkühl"), ranked)
            assertEquals(0, order.rank("Obst & Gemüse"))
            assertEquals(CatalogGroup.HOUSEHOLD.ordinal, order.rank("Haushalt"))
        }

        @Test
        fun `a group name counts in either language, ignoring case`() {
            assertEquals(order.rank("Tiefkühl"), order.rank("frozen"))
            assertTrue(checkNotNull(order.rank("Kühlregal")) < checkNotNull(order.rank("FROZEN ")))
        }

        @Test
        fun `another category has no rank`() {
            assertNull(order.rank("Bäcker"))
        }
    }
}

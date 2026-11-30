package io.github.tycho991.kombu.ingredientparser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** Task 1.1 of shopping-quantities: the stored form, typed input, adding up and the chips (design D1, D2). */
class ShoppingQuantityTest {
    private fun q(stored: String) = checkNotNull(ShoppingQuantity.parse(stored)) { stored }

    @Nested
    inner class StoredForm {
        @ParameterizedTest
        @ValueSource(strings = ["2", "500 g", "1.5 kg", "250 ml", "0.5 l", "1 package", "3 can", "1 bunch", "0.125 kg"])
        fun `every unit and decimals survive a round trip`(stored: String) {
            assertEquals(stored, q(stored).toStored())
        }

        @Test
        fun `a count has no unit and the number has no trailing zeros`() {
            assertEquals(ShoppingQuantity(Rational.of(2)), q("2"))
            assertEquals("1.5 l", ShoppingQuantity(Rational.of(3, 2), ShoppingUnit.LITER).toStored())
            assertEquals("2 kg", ShoppingQuantity(Rational.of(2_000, 1_000), ShoppingUnit.KILOGRAM).toStored())
        }

        @ParameterizedTest
        @ValueSource(strings = ["", "0", "0 g", "1,5 l", "1.5", "2 cups", "2 G", " 2", "2  g", "1.2345 kg", "g", "-1"])
        fun `anything else is not read`(stored: String) {
            assertNull(ShoppingQuantity.parse(stored))
        }

        @Test
        fun `invalid quantities cannot be made`() {
            assertThrows<IllegalArgumentException> { ShoppingQuantity(Rational.ZERO) }
            assertThrows<IllegalArgumentException> { ShoppingQuantity(Rational.of(3, 2)) }
            assertThrows<IllegalArgumentException> { ShoppingQuantity(Rational.of(1, 3), ShoppingUnit.LITER) }
        }
    }

    @Nested
    inner class TypedInput {
        @ParameterizedTest(name = "{0}")
        @CsvSource(
            delimiter = '|',
            value = [
                "500g Mehl|500 g|Mehl",
                "500 g Mehl|500 g|Mehl",
                "2 Äpfel|2|Äpfel",
                "3 Stück Kiwi|3|Kiwi",
                "1 Pck. Hefe|1 package|Hefe",
                "2 Packungen Butter|2 package|Butter",
                "0,5 l Milch|0.5 l|Milch",
                "1.5 kg Kartoffeln|1.5 kg|Kartoffeln",
                "250 ml Sahne|250 ml|Sahne",
                "2 cans tomatoes|2 can|tomatoes",
                "2 cans of tomatoes|2 can|tomatoes",
                "1 Bund Petersilie|1 bunch|Petersilie",
                "  2 Eier  |2|Eier",
                "500 g Mehl (Type 405)|500 g|Mehl (Type 405)",
                "99 Luftballons|99|Luftballons",
            ],
        )
        fun `a quantity in front becomes the quantity`(text: String, stored: String, name: String) {
            assertEquals(q(stored) to name, ShoppingQuantity.fromInput(text))
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(
            strings = [
                "2-3 Zwiebeln",
                "ca. 200 g Käse",
                "4711 Echt Kölnisch Wasser",
                "100 Servietten",
                "1/3 l Milch",
                "1,5 Äpfel",
                "2 EL Öl",
                "500 g",
                "3",
                "7up",
                "Milch",
                "Milch 2",
                "1 (400 g) can tomatoes",
            ],
        )
        fun `other text stays the name`(text: String) {
            assertEquals(null to text, ShoppingQuantity.fromInput(text))
        }

        @Test
        fun `the name is trimmed and empty input gives an empty name`() {
            assertEquals(null to "Milch", ShoppingQuantity.fromInput("  Milch "))
            assertEquals(null to "", ShoppingQuantity.fromInput("   "))
        }
    }

    @Nested
    inner class AddingUp {
        @ParameterizedTest(name = "{0} + {1} = {2}")
        @CsvSource(
            delimiter = '|',
            value = [
                "1|1|2",
                "2|3|5",
                "500 g|250 g|750 g",
                "500 g|1 kg|1.5 kg",
                "1 kg|500 g|1.5 kg",
                "600 g|400 g|1 kg",
                "200 g|300 g|500 g",
                "0.5 kg|0.25 kg|0.75 kg",
                "250 ml|1 l|1.25 l",
                "0.5 l|0.5 l|1 l",
                "1 package|2 package|3 package",
                "1 can|1 can|2 can",
                "1 bunch|1 bunch|2 bunch",
                "0.5 g|1 kg|1000.5 g",
            ],
        )
        fun `quantities that fit add up`(first: String, second: String, sum: String) {
            assertEquals(q(sum), q(first) + q(second))
        }

        @ParameterizedTest(name = "{0} + {1}")
        @CsvSource(
            delimiter = '|',
            value = ["1 package|500 g", "500 g|250 ml", "2|1 can", "1 l|1 kg", "1 bunch|1 package"],
        )
        fun `other pairs do not add up`(first: String, second: String) {
            assertNull(q(first) + q(second))
        }

        @Test
        fun `a missing quantity counts as one piece`() {
            assertEquals(q("3"), ShoppingQuantity.ONE + q("2"))
        }
    }

    @Nested
    inner class Chips {
        @Test
        fun `every unit offers its typical values`() {
            val expected = mapOf(
                null to "1 2 3 4 5 6 10 12",
                ShoppingUnit.PACKAGE to "1 2 3 4 5 6 10 12",
                ShoppingUnit.CAN to "1 2 3 4 5 6 10 12",
                ShoppingUnit.BUNCH to "1 2 3 4 5 6 10 12",
                ShoppingUnit.GRAM to "100 125 200 250 500 750",
                ShoppingUnit.KILOGRAM to "0.5 1 1.5 2 2.5 5",
                ShoppingUnit.MILLILITER to "100 200 250 500 750",
                ShoppingUnit.LITER to "0.5 1 1.5 2 3 6",
            )
            expected.forEach { (unit, values) ->
                val chips = ShoppingQuantity.chips(unit)
                assertEquals(values, chips.joinToString(" ") { it.toStored().substringBefore(' ') }, "$unit")
                assertEquals(setOf(unit), chips.map { it.unit }.toSet())
            }
        }
    }
}

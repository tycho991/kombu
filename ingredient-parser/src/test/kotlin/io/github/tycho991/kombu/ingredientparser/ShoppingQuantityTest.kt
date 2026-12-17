package io.github.tycho991.kombu.ingredientparser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/**
 * Task 1.1 of shopping-quantities and tasks 1.1–1.2 and 6.1 of item-details-redesign: the stored form, typed
 * input, adding up, the wheel steps and a quantity typed on its own.
 */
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
            assertEquals(null to "0 Äpfel", ShoppingQuantity.fromInput("0 Äpfel"))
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
    inner class Steps {
        @Test
        fun `every unit has the steps of the spec table`() {
            val expected = mapOf(
                null to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50 60 75 100",
                ShoppingUnit.GRAM to
                    "10 20 25 50 75 100 125 150 200 250 300 400 500 750 1000 1500 2000 2500 3000 4000 5000",
                ShoppingUnit.KILOGRAM to "0.25 0.5 0.75 1 1.5 2 2.5 3 4 5 7.5 10 15 20 25 30 40 50",
                ShoppingUnit.MILLILITER to
                    "10 20 50 100 125 150 200 250 300 330 400 500 750 1000 1500 2000 2500 3000 4000 5000",
                ShoppingUnit.LITER to "0.2 0.25 0.33 0.5 0.7 0.75 1 1.5 2 3 4 5 6 10 12 15 20 25 30 40 50",
                ShoppingUnit.PACKAGE to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50",
                ShoppingUnit.CAN to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 25 30 40 50",
                ShoppingUnit.BUNCH to "1 2 3 4 5 6 7 8 9 10 12 15 20 25 30 40 50",
            )
            assertEquals(ShoppingUnit.entries.size + 1, expected.size)
            expected.forEach { (unit, values) ->
                val steps = ShoppingQuantity.steps(unit)
                assertEquals(values, steps.joinToString(" ") { it.toStored().substringBefore(' ') }, "$unit")
                assertEquals(setOf(unit), steps.map { it.unit }.toSet())
                steps.forEach { assertEquals(it, ShoppingQuantity.parse(it.toStored())) }
            }
        }

        @Test
        fun `every former step and chip value is still a step`() {
            val former = mapOf(
                null to "1 2 3 4 5 6 7 8 9 10 12 15 18 20 24 30 40 50",
                ShoppingUnit.GRAM to "10 20 25 50 75 100 125 150 200 250 300 400 500 750 1000",
                ShoppingUnit.KILOGRAM to "0.5 1 1.5 2 2.5 3 4 5 7.5 10 15 20 25",
                ShoppingUnit.MILLILITER to "10 20 50 100 125 150 200 250 300 330 400 500 750 1000",
                ShoppingUnit.LITER to "0.2 0.25 0.33 0.5 0.7 0.75 1 1.5 2 3 4 5 6 10 12 20",
                ShoppingUnit.PACKAGE to "1 2 3 4 5 6 8 10 12 15 20 24",
                ShoppingUnit.CAN to "1 2 3 4 5 6 8 10 12 24",
                ShoppingUnit.BUNCH to "1 2 3 4 5 6 10 12",
            )
            former.forEach { (unit, values) ->
                val steps = ShoppingQuantity.steps(unit).map { it.toStored().substringBefore(' ') }
                values.split(' ').forEach { assertTrue(it in steps, "$it $unit") }
            }
        }
    }

    @Nested
    inner class Entry {
        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource(
            delimiter = '|',
            value = [
                "0,7 l|0.7 l",
                "0.7 l|0.7 l",
                "500g|500 g",
                "3 Dosen|3 can",
                "2 packages|2 package",
                "2|2",
                "  1,5 kg |1.5 kg",
                "1 Bund|1 bunch",
                "99|99",
            ],
        )
        fun `a quantity on its own is read`(text: String, stored: String) {
            assertEquals(q(stored), ShoppingQuantity.fromEntry(text))
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "etwa zwei", "2-3", "ca. 200 g", "150", "0,1234 l", "2 l Milch", "", "  ", "Milch", "1,5", "0", "0 g",
                "0,0 l",
            ],
        )
        fun `anything else is not read`(text: String) {
            assertNull(ShoppingQuantity.fromEntry(text))
        }
    }

    /** Task 1.1 of smarter-quantities: a number typed without unit takes the wheel's unit. */
    @Nested
    inner class EntryInTheWheelUnit {
        @ParameterizedTest
        @CsvSource(
            delimiter = '|',
            value = [
                "750|GRAM|750 g",
                "1,5|KILOGRAM|1.5 kg",
                "1.5|KILOGRAM|1.5 kg",
                "150|MILLILITER|150 ml",
                "0,33|LITER|0.33 l",
                "2|PACKAGE|2 package",
                "1 kg|GRAM|1 kg",
                "2 Stück|GRAM|2",
                "3 Dosen|GRAM|3 can",
                "0,125|KILOGRAM|0.125 kg",
            ],
        )
        fun `a number alone is an amount in the given unit`(text: String, unit: ShoppingUnit, stored: String) {
            assertEquals(q(stored), ShoppingQuantity.fromEntry(text, unit))
        }

        @ParameterizedTest
        @CsvSource(
            delimiter = '|',
            value = ["0,0005|KILOGRAM", "0|GRAM", "2-3|GRAM", "etwa zwei|LITER", "ca. 200|GRAM", "750 Mehl|GRAM"],
        )
        fun `other text is not read`(text: String, unit: ShoppingUnit) {
            assertNull(ShoppingQuantity.fromEntry(text, unit))
        }

        @Test
        fun `with a count the rules of a count stay`() {
            assertNull(ShoppingQuantity.fromEntry("1,5", null))
            assertNull(ShoppingQuantity.fromEntry("150", null))
            assertEquals(q("2"), ShoppingQuantity.fromEntry("2", null))
        }
    }

    /** Task 1.2 of smarter-quantities: converting between the metric units. */
    @Nested
    inner class Converting {
        @ParameterizedTest
        @CsvSource(
            delimiter = '|',
            value = [
                "500 g|KILOGRAM|0.5 kg",
                "0.33 l|MILLILITER|330 ml",
                "7.5 kg|GRAM|7500 g",
                "125 g|KILOGRAM|0.125 kg",
                "1500 ml|LITER|1.5 l",
                "2 l|LITER|2 l",
            ],
        )
        fun `grams and kilograms, millilitres and litres convert`(stored: String, unit: ShoppingUnit, result: String) {
            assertEquals(q(result), q(stored).convertedTo(unit))
        }

        @Test
        fun `a count converts only to a count`() {
            assertEquals(q("2"), q("2").convertedTo(null))
            assertNull(q("2").convertedTo(ShoppingUnit.PACKAGE))
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = ["0.1 g|KILOGRAM", "1 l|GRAM", "500 g|MILLILITER", "1 package|GRAM"])
        fun `other pairs and too many decimals give nothing`(stored: String, unit: ShoppingUnit) {
            assertNull(q(stored).convertedTo(unit))
        }

        @Test
        fun `the kind tells whether a quantity converts`() {
            assertTrue(q("2.5 g").convertsTo(ShoppingUnit.KILOGRAM))
            assertTrue(q("1 l").convertsTo(ShoppingUnit.MILLILITER))
            assertTrue(q("2").convertsTo(null))
            assertTrue(!q("1 l").convertsTo(ShoppingUnit.GRAM))
            assertTrue(!q("2").convertsTo(ShoppingUnit.PACKAGE))
        }
    }
}

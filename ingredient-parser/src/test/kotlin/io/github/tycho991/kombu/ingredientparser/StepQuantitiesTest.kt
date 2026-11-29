package io.github.tycho991.kombu.ingredientparser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.Locale
import kotlin.random.Random

/** Task 1.2 of cooking-mode: spec "Quantities in step text", design D2. The sentences are invented. */
class StepQuantitiesTest {
    private val german = Locale.GERMAN
    private val two = Rational.of(2)

    private fun shown(text: String, factor: Rational = two, locale: Locale = german) =
        StepQuantities.display(text, locale, factor).text

    @Nested
    inner class SpecScenarios {
        @Test
        fun `scales a step`() {
            val text = "200 g Mehl und 1/2 TL Salz unterrühren"

            assertEquals("400 g Mehl und 1 TL Salz unterrühren", shown(text))
            assertEquals(2, StepQuantities.find(text).size)
        }

        @Test
        fun `leaves numbers without a measuring unit alone`() {
            val text = "3 Eier bei 180 °C 20 Minuten backen, 2 cm dick"

            assertEquals(text, shown(text))
            assertTrue(StepQuantities.find(text).isEmpty())
        }

        @Test
        fun `scales glued units and ranges`() {
            assertEquals("500ml Milch, dann 4–6 EL Zucker", shown("250ml Milch, dann 2–3 EL Zucker"))
        }

        @Test
        fun `writes quantities in the form of their unit at factor one`() {
            assertEquals("½ TL Salz", shown("1/2 TL Salz", Rational.ONE))
        }
    }

    @Nested
    inner class Units {
        @ParameterizedTest
        @CsvSource(
            "'100 mg Safran', '200 mg Safran'",
            "'100 g Zucker', '200 g Zucker'",
            "'1 kg Kartoffeln', '2 kg Kartoffeln'",
            "'100 ml Sahne', '200 ml Sahne'",
            "'4 cl Rum', '8 cl Rum'",
            "'1,5 l Wasser', '3 l Wasser'",
            "'1 EL Öl', '2 EL Öl'",
            "'1 TL Zimt', '2 TL Zimt'",
            "'1 KL Honig', '2 KL Honig'",
            "'1 Prise Salz', '2 Prise Salz'",
            "'1 cup flour', '2 cup flour'",
            "'1 tbsp oil', '2 tbsp oil'",
            "'1 tsp salt', '2 tsp salt'",
            "'4 oz butter', '8 oz butter'",
            "'1 lb beef', '2 lb beef'",
            "'1 pint milk', '2 pint milk'",
            "'1 quart stock', '2 quart stock'",
            "'1 gallon water', '2 gallon water'",
            "'1 dash bitters', '2 dash bitters'",
            "'3 drops vanilla', '6 drops vanilla'",
        )
        fun `every measure scales`(text: String, expected: String) {
            assertEquals(expected, shown(text, locale = Locale.ENGLISH).replace('.', ','))
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "in 4 Scheiben schneiden",
                "2 Zehen Knoblauch hacken",
                "1 Dose Tomaten dazugeben",
                "3 Eier verquirlen",
                "bei 180 °C backen",
                "20 Minuten ruhen lassen",
                "2 cm dick ausrollen",
                "1 Bund Petersilie hacken",
                "2 Päckchen Hefe auflösen",
            ],
        )
        fun `counting units and other numbers are not found`(text: String) {
            assertTrue(StepQuantities.find(text).isEmpty(), text)
            assertEquals(text, shown(text))
        }

        @Test
        fun `only measures count as measure units`() {
            assertTrue(IngredientUnit.GRAM.isMeasure)
            assertTrue(IngredientUnit.PINCH.isMeasure)
            assertFalse(IngredientUnit.SLICE.isMeasure)
            assertFalse(IngredientUnit.CAN.isMeasure)
            assertFalse(IngredientUnit.PIECE.isMeasure)
        }
    }

    @Nested
    inner class Positions {
        @Test
        fun `report quantity unit and positions`() {
            val text = "Dann 250ml Milch zugeben"
            val found = StepQuantities.find(text).single()

            assertEquals("250", text.substring(found.start, found.end))
            assertEquals(IngredientUnit.MILLILITER, found.unit)
            assertEquals("ml", found.unitText)
            assertEquals(Amount(Rational.of(250)), found.amount)
        }

        @Test
        fun `keep an approximation word outside the replaced quantity`() {
            val text = "ca. 200 g Mehl"
            val found = StepQuantities.find(text).single()

            assertEquals("200", text.substring(found.start, found.end))
            assertEquals("ca. 400 g Mehl", shown(text))
        }

        @Test
        fun `highlight the new quantity with its unit`() {
            val scaled = StepQuantities.display("Erst 200 g Mehl, dann 1/2 TL Salz.", german, two)

            assertEquals(
                listOf("400 g", "1 TL"),
                scaled.highlights.map { scaled.text.substring(it.first, it.last + 1) },
            )
        }

        @Test
        fun `do not start inside a word or a number`() {
            assertTrue(StepQuantities.find("Vitamin B12g, Code 1x2 g").isEmpty())
            assertEquals("Variante 2,5 g", shown("Variante 2,5 g", Rational.ONE))
        }
    }

    @Nested
    inner class Robustness {
        @Test
        fun `rejects a factor that is not positive`() {
            assertThrows<IllegalArgumentException> { StepQuantities.display("1 g", german, Rational.ZERO) }
        }

        @Test
        fun `never throws`() {
            assertTrue(StepQuantities.find("").isEmpty())
            val random = Random(11)
            val alphabet = "0123456789 ,./½-–gmlELTca~Salz()"
            repeat(2_000) {
                val text = String(CharArray(random.nextInt(0, 40)) { alphabet[random.nextInt(alphabet.length)] })
                val scaled = StepQuantities.display(text, german, two)
                scaled.highlights.forEach { assertTrue(it.last < scaled.text.length) }
            }
        }
    }
}

package io.github.tycho991.kombu.ingredientparser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** Task 1.1 of recipe-shopping: the shopping form of an ingredient line (design D1). */
class ShoppingIngredientTest {
    private fun of(line: String, factor: Rational = Rational.ONE) =
        ShoppingIngredient.of(IngredientParser.parse(line), factor)

    private fun stored(line: String, factor: Rational = Rational.ONE) = of(line, factor)?.quantity?.toStored()

    @Nested
    inner class ShoppingForm {
        @Test
        fun `name without notes`() {
            assertEquals(ShoppingIngredient("Mehl", q("50 g")), of("50 g Mehl, zum Bestäuben"))
        }

        @Test
        fun `line without quantity`() {
            assertEquals(ShoppingIngredient("Salz und Pfeffer"), of("Salz und Pfeffer, nach Geschmack"))
            assertEquals(ShoppingIngredient("Saft von 3 Orangen"), of("Saft von 3 Orangen"))
        }

        @ParameterizedTest
        @ValueSource(strings = ["Für die Füllung:", "1 Prise(n)", "(optional)", ", gehackt"])
        fun `heading and empty name give no result`(line: String) {
            assertNull(of(line))
        }

        @Test
        fun `the factor must be positive`() {
            assertThrows<IllegalArgumentException> { of("200 g Mehl", Rational.ZERO) }
        }
    }

    @Nested
    inner class QuantitiesToBuy {
        @Test
        fun `metric quantity scaled`() {
            assertEquals(ShoppingIngredient("Mehl", q("300 g")), of("200 g Mehl", Rational.of(3, 2)))
        }

        @Test
        fun `half a lime`() {
            assertEquals(ShoppingIngredient("Limette", q("1")), of("1/2 Limette (Saft und Abrieb)"))
        }

        @Test
        fun `kitchen measure`() {
            assertEquals(ShoppingIngredient("Olivenöl"), of("2 EL Olivenöl"))
        }

        @Test
        fun `range and centilitres`() {
            assertEquals(ShoppingIngredient("Zwiebeln", q("3")), of("2-3 Zwiebeln"))
            assertEquals(ShoppingIngredient("Rum", q("40 ml")), of("4 cl Rum"))
        }

        @ParameterizedTest
        @CsvSource(
            "500 g Quark, 1, 500 g",
            "1 kg Kartoffeln, 1, 1 kg",
            "250 ml Milch, 1, 250 ml",
            "1 l Brühe, 1, 1 l",
            "1 Pck. Backpulver, 1, 1 package",
            "1 Packung Nudeln, 1, 1 package",
            "1 Dose Tomaten, 1, 1 can",
            "1 Bund Petersilie, 1, 1 bunch",
            "2 Stück Ingwer, 1, 2",
            "3 Eier, 1, 3",
        )
        fun `every shopping unit is kept`(line: String, factor: String, expected: String) {
            assertEquals(expected, stored(line, checkNotNull(Rational.parse(factor))))
        }

        @ParameterizedTest
        @CsvSource(
            "1 Zwiebel, 1/3, 1",
            "2 Eier, 3/2, 3",
            "1 Dose Tomaten, 3/2, 2 can",
            "1 Pck. Hefe, 1/3, 1 package",
            "1 Bund Dill, 3/2, 2 bunch",
            "100 g Butter, 1/3, 34 g",
            "100 ml Sahne, 1/3, 34 ml",
            "1 kg Mehl, 1/3, 0.334 kg",
            "1 l Milch, 1/3, 0.334 l",
            "1.5 kg Rinderbraten, 3/2, 2.25 kg",
            "7 cl Gin, 1/3, 24 ml",
        )
        fun `rounding up`(line: String, factor: String, expected: String) {
            assertEquals(expected, stored(line, checkNotNull(Rational.parse(factor))))
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "2 TL Zucker", "1 Prise Salz", "1 Tasse Reis", "2 Zehen Knoblauch", "3 Scheiben Toast",
                "1 Stange Lauch", "2 oz cheese", "1 lb butter", "500 mg Ascorbinsäure", "1 KL Zimt",
            ],
        )
        fun `every other unit gives no quantity`(line: String) {
            val result = checkNotNull(of(line)) { line }
            assertNull(result.quantity, line)
        }

        @Test
        fun `approximate quantities count as stated`() {
            assertEquals(ShoppingIngredient("Mehl", q("200 g")), of("ca. 200 g Mehl"))
        }

        @Test
        fun `zero gives no quantity`() {
            assertEquals(ShoppingIngredient("Salz"), of("0 g Salz"))
        }
    }

    @Nested
    inner class CeilingOfRational {
        @Test
        fun `rounds up to the step`() {
            assertEquals(Rational.ONE, Rational.of(1, 3).ceilTo(1))
            assertEquals(Rational.of(334, 1_000), Rational.of(1, 3).ceilTo(1_000))
            assertEquals(Rational.of(2), Rational.of(2).ceilTo(1))
            assertEquals(Rational.of(3, 2), Rational.of(3, 2).ceilTo(1_000))
        }

        @Test
        fun `the step must be positive`() {
            assertThrows<IllegalArgumentException> { Rational.ONE.ceilTo(0) }
        }
    }

    private fun q(stored: String) = checkNotNull(ShoppingQuantity.parse(stored)) { stored }
}

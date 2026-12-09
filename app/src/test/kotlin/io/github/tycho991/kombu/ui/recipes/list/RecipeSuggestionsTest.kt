package io.github.tycho991.kombu.ui.recipes.list

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** Task 3.2 of thumb-reach-layout: matching and ordering the recipe suggestions (design D6). */
class RecipeSuggestionsTest {
    private val soup = RecipeSuggestion(1, "Rote Linsensuppe")
    private val cake = RecipeSuggestion(2, "Linzer Torte")
    private val pancakes = RecipeSuggestion(3, "Pfannkuchen")
    private val stew = RecipeSuggestion(4, "Crème-brûlée-Eintopf")
    private val curry = RecipeSuggestion(5, "Curry (vegan)")
    private val all = listOf(soup, cake, pancakes, stew, curry)

    private fun names(query: String, weights: Map<Long, Double> = emptyMap()) =
        recipeSuggestions(query, all, weights, Locale.GERMAN).map { it.name }

    @Test
    fun matchingAWord() {
        assertEquals(listOf("Linzer Torte", "Rote Linsensuppe"), names("lin"))
        assertEquals(listOf("Rote Linsensuppe", "Linzer Torte"), names(" LIN ", mapOf(1L to 0.4)))
    }

    @Test
    fun ignoresAccents() {
        assertEquals(listOf("Crème-brûlée-Eintopf"), names("brule"))
        assertEquals(listOf("Crème-brûlée-Eintopf"), names("crè"))
        assertEquals(listOf("Crème-brûlée-Eintopf"), names("eintopf"))
    }

    @Test
    fun aWordAfterPunctuation() {
        assertEquals(listOf("Curry (vegan)"), names("veg"))
    }

    @Test
    fun theEmptyFieldSuggestsTheLikelyByWeightThenName() {
        val weights = mapOf(1L to 1.0, 2L to 2.5, 3L to 1.0)

        assertEquals(listOf("Linzer Torte", "Pfannkuchen", "Rote Linsensuppe"), names("", weights))
        assertEquals(emptyList<String>(), names(""))
    }

    @Test
    fun atMostEight() {
        val many = (1..12).map { RecipeSuggestion(it.toLong(), "Suppe $it") }

        assertEquals(RECIPE_SUGGESTION_LIMIT, recipeSuggestions("su", many, emptyMap(), Locale.GERMAN).size)
    }
}

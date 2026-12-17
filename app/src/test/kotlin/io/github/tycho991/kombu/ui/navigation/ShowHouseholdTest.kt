package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tasks 1.1 and 1.2 of tag-scan-keeps-screens: a scan shows the household area on top and closes nothing. */
class ShowHouseholdTest {
    @Test
    fun `a household area on top stays`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.Household())

        backStack.showHouseholdFromOutside()

        assertEquals(listOf(Route.RecipeList, Route.Household()), backStack.toList())
    }

    @Test
    fun `without a household area one opens above the current screen`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.showHouseholdFromOutside()

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Household()), backStack.toList())
    }

    @Test
    fun `a household area further down stays with the screens above it and another opens on top`() {
        val below = listOf(Route.Household(), Route.RecipeEditor(sharedText = "Suppe", attempt = "a"), Route.Account())
        val backStack = NavBackStack<NavKey>(*below.toTypedArray())

        backStack.showHouseholdFromOutside()

        assertEquals(below, backStack.take(below.size))
        val opened = backStack.last() as Route.Household
        assertTrue(opened.attempt.isNotEmpty())
        assertEquals(backStack.size, backStack.toSet().size)
    }

    @Test
    fun `again gives the household area an attempt of its own`() {
        val copy = Route.Household().again() as Route.Household

        assertTrue(copy.attempt.isNotEmpty())
    }
}

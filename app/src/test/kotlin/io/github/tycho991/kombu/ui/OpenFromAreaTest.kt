package io.github.tycho991.kombu.ui

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.ui.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Test

/** Screens opened from an area's top bar or menu (spec app-settings, "Settings from every area"). */
class OpenFromAreaTest {
    @Test
    fun `settings open on top of the area`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList)

        backStack.openFromArea(Route.ShoppingList, Route.Account)

        assertEquals(listOf(Route.ShoppingList, Route.Account), backStack.toList())
    }

    @Test
    fun `the plan opens its screens also when it shows a chosen day`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(day = 1L))

        backStack.openFromArea(Route.Plan(day = 1L), Route.SlotTimes)

        assertEquals(listOf(Route.Plan(day = 1L), Route.SlotTimes), backStack.toList())
    }

    @Test
    fun `a second request while the settings are on top changes nothing`() {
        val backStack = NavBackStack<NavKey>(Route.Household)

        backStack.openFromArea(Route.Household, Route.Account)
        backStack.openFromArea(Route.Household, Route.Account)

        assertEquals(listOf(Route.Household, Route.Account), backStack.toList())
    }

    @Test
    fun `a request while another screen of the area slides in changes nothing`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList)

        backStack.openFromArea(Route.ShoppingList, Route.ManageLists)
        backStack.openFromArea(Route.ShoppingList, Route.Account)

        assertEquals(listOf(Route.ShoppingList, Route.ManageLists), backStack.toList())
    }

    @Test
    fun `a request from an area that is being left changes nothing`() {
        // The area bar has just replaced the shopping list by the household; the list still fades out.
        val backStack = NavBackStack<NavKey>(Route.Household)

        backStack.openFromArea(Route.ShoppingList, Route.ManageLists)

        assertEquals(listOf(Route.Household), backStack.toList())
    }
}

package io.github.tycho991.kombu.ui

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.ui.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Test

/** The way from an area's menu to the settings (spec app-settings, "Settings from every area"). */
class OpenSettingsTest {
    @Test
    fun `settings open on top of the area`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList)

        backStack.openSettings()

        assertEquals(listOf(Route.ShoppingList, Route.Account), backStack.toList())
    }

    @Test
    fun `a second request while the settings are on top changes nothing`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList)

        backStack.openSettings()
        backStack.openSettings()

        assertEquals(listOf(Route.ShoppingList, Route.Account), backStack.toList())
    }
}

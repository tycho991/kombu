package io.github.tycho991.kombu.ui.navigation

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.ShoppingPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Task 1.1 of navigation-guards: the back-stack helpers act only from the screen on top (spec navigation). */
class BackStackTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences by lazy {
        ShoppingPreferences(
            PreferenceDataStoreFactory.create(scope = storeScope) { folder.root.resolve("shopping.preferences_pb") },
        )
    }

    @After
    fun closeStore() = storeScope.cancel()

    @Test
    fun `a screen opens on top of the screen it was opened from`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList)

        backStack.openFrom(Route.ShoppingList, Route.Account)

        assertEquals(listOf(Route.ShoppingList, Route.Account), backStack.toList())
    }

    @Test
    fun `the plan opens its screens also when it shows a chosen day`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(day = 1L))

        backStack.openFrom(Route.Plan(day = 1L), Route.SlotTimes)

        assertEquals(listOf(Route.Plan(day = 1L), Route.SlotTimes), backStack.toList())
    }

    @Test
    fun `the plan of another day is another screen`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(day = 1L))

        backStack.openFrom(Route.Plan(), Route.SlotTimes)

        assertEquals(listOf(Route.Plan(day = 1L)), backStack.toList())
    }

    @Test
    fun `a second tap on the same recipe opens it once`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList)

        backStack.openFrom(Route.RecipeList, Route.RecipeDetail(3))
        backStack.openFrom(Route.RecipeList, Route.RecipeDetail(3))

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a tap while another screen slides in opens nothing`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.openFrom(Route.RecipeDetail(3), Route.RecipeEditor(3))
        backStack.openFrom(Route.RecipeDetail(3), Route.Cooking(3))

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3), Route.RecipeEditor(3)), backStack.toList())
    }

    @Test
    fun `a tap on an area that is being left opens nothing`() {
        // The area bar has just replaced the shopping list by the household; the list still fades out.
        val backStack = NavBackStack<NavKey>(Route.Household)

        backStack.openFrom(Route.ShoppingList, Route.TaskConflict(5))

        assertEquals(listOf(Route.Household), backStack.toList())
    }

    @Test
    fun `back closes the screen on top`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList, Route.ManageLists)

        backStack.closeFrom(Route.ManageLists)

        assertEquals(listOf(Route.ShoppingList), backStack.toList())
    }

    @Test
    fun `a second back on the same screen closes nothing more`() {
        val backStack = NavBackStack<NavKey>(Route.ShoppingList, Route.ManageLists)

        backStack.closeFrom(Route.ManageLists)
        backStack.closeFrom(Route.ManageLists)

        assertEquals(listOf(Route.ShoppingList), backStack.toList())
    }

    @Test
    fun `back from a screen that is not on top closes nothing`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3))

        backStack.closeFrom(Route.RecipeDetail(3))

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3)), backStack.toList())
    }

    @Test
    fun `back never closes the only screen`() {
        val backStack = NavBackStack<NavKey>(Route.Account)

        backStack.closeFrom(Route.Account)

        assertEquals(listOf(Route.Account), backStack.toList())
    }

    @Test
    fun `an area opens from the screen on top and becomes the area used last`() = runBlocking {
        val backStack = NavBackStack<NavKey>(Route.Plan(day = 1L))

        coroutineScope { backStack.showAreaFrom(Route.Plan(day = 1L), Area.SHOPPING, this, preferences) }

        assertEquals(listOf(Route.ShoppingList), backStack.toList())
        assertEquals(Area.SHOPPING, preferences.lastArea.first())
    }

    @Test
    fun `an area opens on the given root`() = runBlocking {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        coroutineScope { backStack.showAreaFrom(Route.RecipeDetail(3), Area.PLAN, this, preferences, Route.Plan(9L)) }

        assertEquals(listOf(Route.Plan(9L)), backStack.toList())
        assertEquals(Area.PLAN, preferences.lastArea.first())
    }

    @Test
    fun `an area from a screen that fades out is neither opened nor remembered`() = runBlocking {
        // The area bar has just chosen the recipes; the plan still fades out.
        val backStack = NavBackStack<NavKey>(Route.RecipeList)
        preferences.setLastArea(Area.RECIPES)

        coroutineScope { backStack.showAreaFrom(Route.Plan(), Area.SHOPPING, this, preferences) }

        assertEquals(listOf(Route.RecipeList), backStack.toList())
        assertEquals(Area.RECIPES, preferences.lastArea.first())
    }

    @Test
    fun `a link import from the list opens nothing while another screen is on top`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.openLinkImport(LINK, from = Route.RecipeList)

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a link import opens on top of the list`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList)

        backStack.openLinkImport(LINK, from = Route.RecipeList)

        assertEquals(LINK, (backStack.last() as Route.LinkImport).url)
        assertEquals(2, backStack.size)
    }

    @Test
    fun `a shared link opens its import whatever is on top and replaces an earlier one`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.LinkImport(LINK, "old"), Route.Account)

        backStack.openLinkImport(LINK)

        val import = backStack.last() as Route.LinkImport
        assertEquals(LINK, import.url)
        assertNotEquals("old", import.attempt)
        assertEquals(listOf(Route.RecipeList, Route.Account, import), backStack.toList())
    }

    // Task 1.1 of outside-link-guards: links from outside never open a screen twice.

    @Test
    fun `a screen from outside opens on top of whatever is there`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.Account)

        backStack.openFromOutside(Route.RecipeDetail(3))

        assertEquals(listOf(Route.RecipeList, Route.Account, Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a screen from outside that is on top stays once`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.openFromOutside(Route.RecipeDetail(3))

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a screen from outside that is further down moves to the top`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3), Route.Account)

        backStack.openFromOutside(Route.RecipeDetail(3))

        assertEquals(listOf(Route.RecipeList, Route.Account, Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a recipe from outside opens a new view when none is there`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(5))

        backStack.openRecipeFromOutside(3)

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(5), Route.RecipeDetail(3)), backStack.toList())
    }

    @Test
    fun `a recipe from outside keeps its view on top with other servings`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(), Route.RecipeDetail(3, servings = 4))

        backStack.openRecipeFromOutside(3)

        assertEquals(listOf(Route.Plan(), Route.RecipeDetail(3, servings = 4)), backStack.toList())
    }

    @Test
    fun `a recipe from outside moves its view further down to the top with its servings`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(), Route.RecipeDetail(3, servings = 4), Route.Account)

        backStack.openRecipeFromOutside(3)

        assertEquals(listOf(Route.Plan(), Route.Account, Route.RecipeDetail(3, servings = 4)), backStack.toList())
    }

    @Test
    fun `a recipe from outside leaves a single view of the recipe`() {
        val backStack = NavBackStack<NavKey>(
            Route.RecipeDetail(3),
            Route.Plan(),
            Route.RecipeDetail(3, servings = 4),
            Route.Account,
        )

        backStack.openRecipeFromOutside(3)

        assertEquals(listOf(Route.Plan(), Route.Account, Route.RecipeDetail(3, servings = 4)), backStack.toList())
    }

    @Test
    fun `a notification moves a recipe view with other servings further down to the top`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(), Route.RecipeDetail(3, servings = 6), Route.Account)

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(
            listOf(Route.Plan(), Route.Account, Route.RecipeDetail(3, servings = 6), Route.Cooking(3, step = 2)),
            backStack.toList(),
        )
    }

    @Test
    fun `a notification opens cooking above a new recipe view on an empty back stack`() {
        val backStack = NavBackStack<NavKey>()

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(listOf(Route.RecipeDetail(3), Route.Cooking(3, step = 2)), backStack.toList())
    }

    @Test
    fun `a notification opens cooking directly above the recipe view on top`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(
            listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3, step = 2)),
            backStack.toList(),
        )
    }

    @Test
    fun `a notification keeps the recipe view on top also with other servings`() {
        val backStack = NavBackStack<NavKey>(Route.Plan(), Route.RecipeDetail(3, servings = 6))

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(
            listOf(Route.Plan(), Route.RecipeDetail(3, servings = 6), Route.Cooking(3, step = 2)),
            backStack.toList(),
        )
    }

    @Test
    fun `a notification changes nothing while cooking of the recipe is on top`() {
        val stack = listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3, step = 1))
        val backStack = NavBackStack<NavKey>(*stack.toTypedArray())

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(stack, backStack.toList())
    }

    @Test
    fun `a notification moves a recipe view further down to the top`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3), Route.Account)

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(
            listOf(Route.RecipeList, Route.Account, Route.RecipeDetail(3), Route.Cooking(3, step = 2)),
            backStack.toList(),
        )
    }

    @Test
    fun `a notification moves an equal cooking mode further down to the top`() {
        val backStack = NavBackStack<NavKey>(
            Route.RecipeList,
            Route.RecipeDetail(3),
            Route.Cooking(3, step = 2),
            Route.RecipeDetail(5),
        )

        backStack.openCookingFromOutside(3, step = 2)

        assertEquals(
            listOf(Route.RecipeList, Route.RecipeDetail(5), Route.RecipeDetail(3), Route.Cooking(3, step = 2)),
            backStack.toList(),
        )
    }

    private companion object {
        const val LINK = "https://example.org/a"
    }
}

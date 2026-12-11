package io.github.tycho991.kombu.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.tycho991.kombu.data.sharing.ShareKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tasks 1.2 and 2.1 of no-equal-keys: a tap never puts a key on the back stack that is there already. */
class EqualKeysTest {
    @Test
    fun `again changes only the attempt of every route a tap opens`() {
        TAPPED.forEach { route ->
            val copy = route.again()

            assertTrue("$route", copy.attempt.isNotEmpty())
            assertNotEquals("$route", route, copy)
            assertEquals("$route", route.toString(), copy.toString().replace(copy.attempt, ""))
        }
    }

    @Test
    fun `again gives a new attempt each time`() {
        assertNotEquals(Route.Account().again(), Route.Account().again())
    }

    @Test
    fun `again leaves an area root as it is`() {
        listOf(Route.RecipeList, Route.ShoppingList, Route.Household, Route.Plan()).forEach { root ->
            assertEquals(root, root.again())
        }
    }

    @Test
    fun `a finished sign-in closes every sign-in screen and nothing else`() {
        val outside = Route.Household
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.SignInAgain(), outside)
        backStack.openFrom(outside, Route.SignInAgain())

        backStack.finishSignIn()

        assertEquals(listOf(Route.RecipeList, outside), backStack.toList())
    }

    @Test
    fun `a tap without an equal screen further down keeps the empty attempt`() {
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3))

        backStack.openFrom(Route.RecipeDetail(3), Route.Cooking(3, servings = 4))

        assertEquals(
            listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3, servings = 4)),
            backStack.toList(),
        )
    }

    @Test
    fun `a tap whose screen is open further down opens one of its own and leaves the rest in place`() {
        val outside = Route.RecipeDetail(3, attempt = "link")
        val below = listOf(Route.RecipeList, Route.RecipeDetail(3), Route.Cooking(3, servings = 4), outside)
        val backStack = NavBackStack<NavKey>(*below.toTypedArray())

        backStack.openFrom(outside, Route.Cooking(3, servings = 4))

        assertEquals(below, backStack.take(below.size))
        val opened = backStack.last() as Route.Cooking
        assertEquals(Route.Cooking(3, servings = 4), opened.copy(attempt = ""))
        assertTrue(opened.attempt.isNotEmpty())
        assertTrue(backStack.allKeysDiffer())
    }

    @Test
    fun `a replacing tap follows the same rule`() {
        val share = Route.Share("/lists/a/", "Lists", ShareKind.CHORE_LIST)
        val backStack = NavBackStack<NavKey>(Route.Household, share, Route.ChoreLists())

        backStack.replaceFrom(Route.ChoreLists(), share)

        assertEquals(listOf(Route.Household, share), backStack.take(2))
        assertEquals(3, backStack.size)
        val opened = backStack.last() as Route.Share
        assertEquals(share, opened.copy(attempt = ""))
        assertTrue(opened.attempt.isNotEmpty())
        assertTrue(backStack.allKeysDiffer())
    }

    @Test
    fun `no route a tap opens is ever on the back stack twice`() {
        TAPPED.forEach { route ->
            val outside = Route.RecipeDetail(9, attempt = "link")
            val backStack = NavBackStack<NavKey>(Route.ShoppingList, route, outside)

            backStack.openFrom(outside, route)
            backStack.openFrom(backStack.last(), route)

            assertEquals("$route", 5, backStack.size)
            assertEquals("$route", route, backStack[1])
            assertTrue("$route", backStack.allKeysDiffer())
        }
    }

    @Test
    fun `closing the upper of two cooking modes leaves the lower one`() {
        val lower = Route.Cooking(3)
        val outside = Route.RecipeDetail(3, attempt = "link")
        val backStack = NavBackStack<NavKey>(Route.RecipeList, Route.RecipeDetail(3), lower, outside)
        backStack.openFrom(outside, Route.Cooking(3))
        val upper = backStack.last()

        backStack.remove(upper)

        assertEquals(listOf(Route.RecipeList, Route.RecipeDetail(3), lower, outside), backStack.toList())
    }

    private fun NavBackStack<NavKey>.allKeysDiffer(): Boolean = toSet().size == size

    private companion object {
        /** Every route a tap opens, as the callers of openFrom and replaceFrom build them. */
        val TAPPED = listOf(
            Route.ManageLists(),
            Route.Categories(1),
            Route.TaskConflict(2),
            Route.RecipeDetail(3),
            Route.RecipeDetail(3, servings = 4),
            Route.RecipeEditor(),
            Route.RecipeEditor(3),
            Route.LinkImport("https://example.org/a"),
            Route.Conflict(3),
            Route.Cooking(3, servings = 4),
            Route.Share("/lists/a/", "Lists", ShareKind.SHOPPING_LIST),
            Route.PlanCalendars(),
            Route.MealConflict(5),
            Route.SlotTimes(),
            Route.ChoreLists(),
            Route.Fairness(),
            Route.Account(),
            Route.SignInAgain(),
        )
    }
}

package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tasks 3.1 to 3.4 of shopping-suggestions in English: group order, categories, reopening and suggestions; the
 * suggestions as the list above the field of thumb-reach-layout (tasks 4.1 to 4.3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1400dp")
class ShoppingSuggestionsTest : ShoppingTestBase() {
    private val yesterday get() = app.now - DAY
    private val lastWeek get() = app.now - 7 * DAY

    private fun type(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.waitForIdle()
    }

    private fun add(text: String) {
        type(text)
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
    }

    private fun waitForSuggestions(vararg first: String) {
        val wanted = first.toList()
        waitUntilRead("suggestions starting with $wanted", ::suggestions) { it.take(wanted.size) == wanted }
    }

    // 3.1 Groups in store order

    @Test
    fun storeOrder() {
        start {
            val list = chosen("shopping", "Shopping")
            item(list, "Peas", "Frozen")
            item(list, "Apples", "Fruit & vegetables")
            item(list, "Cheese", "Cold shelf")
            item(list, "Stamps", "Post office")
        }
        waitFor("Stamps")

        val order = listOf("Apples", "Cheese", "Peas", "Stamps").map(::top)
        assertEquals(order.sorted(), order)
        assertNoGroupHeaders("Fruit & vegetables", "Cold shelf", "Frozen", "Post office")
    }

    // 3.2 Categories for new items

    @Test
    fun fromTheCatalog() {
        lateinit var list: LocalTaskList
        start { list = chosen("shopping", "Shopping") }
        waitFor("Add an item")

        add("Apples")

        waitForCategory("Apples", "Fruit & vegetables")
        assertEquals(listOf("Fruit & vegetables"), items(list).single().categories)
    }

    @Test
    fun learnedByTheHousehold() {
        lateinit var drugstore: LocalTaskList
        start {
            val shopping = chosen("shopping", "Shopping")
            bought(shopping, "Batteries", lastWeek, category = "Checkout")
            drugstore = chosen("drugstore", "Drugstore")
            runBlocking { app.shopping.setLastListId(drugstore.localId) }
        }
        waitFor("Drugstore")

        add("batteries")

        waitForCategory("batteries", "Checkout")
        assertEquals(listOf("Checkout"), items(drugstore).single().categories)
    }

    @Test
    fun unknownItemAndExistingItemsStay() {
        lateinit var list: LocalTaskList
        start {
            list = chosen("shopping", "Shopping")
            item(list, "Batteries")
        }
        waitFor("Batteries")

        add("Birthday card for grandma")

        waitFor("Birthday card for grandma")
        val byName = items(list).associateBy { it.summary }
        assertEquals(emptyList<String>(), byName.getValue("Birthday card for grandma").categories)
        assertEquals(emptyList<String>(), byName.getValue("Batteries").categories)
        assertEquals(TaskState.SYNCED, byName.getValue("Batteries").state)
    }

    // 3.3 Reopening an item bought before

    @Test
    fun milkAgain() {
        lateinit var list: LocalTaskList
        start {
            list = chosen("shopping", "Shopping")
            bought(list, "Milk", lastWeek, category = "Cold shelf", quantity = "2")
        }
        waitFor("Add an item")

        add("milk")

        waitUntilRead("the item reopened", { items(list).single() }) { !it.completed }
        val milk = items(list).single()
        assertEquals("Milk", milk.summary)
        assertEquals(listOf("Cold shelf"), milk.categories)
        assertNull(milk.quantity)
        assertEquals(TaskState.CHANGED, milk.state)
        waitForSyncCalls()
        waitForCategory("Milk", "Cold shelf")
    }

    @Test
    fun reopenedWithAQuantityAndTheLatestOfTwo() {
        lateinit var list: LocalTaskList
        start {
            list = chosen("shopping", "Shopping")
            bought(list, "Flour", lastWeek, uid = "flour-old")
            bought(list, "Flour", yesterday, uid = "flour-new")
        }
        waitFor("Add an item")

        add("1 kg Flour")

        waitUntilRead("an open item", { items(list) }) { items -> items.any { !it.completed } }
        val reopened = items(list).single { !it.completed }
        assertEquals("1 kg", reopened.quantity)
        assertTrue(reopened.localId == items(list).maxOf { it.localId })
        assertEquals(2, items(list).size)
    }

    // 3.4 Suggestions, as a list above the field (tasks 4.1 and 4.2 of thumb-reach-layout)

    @Test
    fun oftenBeatsOnce() {
        start {
            val list = chosen("shopping", "Shopping")
            (1..6).forEach { bought(list, "Milk", app.now - it * 7 * DAY, uid = "milk-$it") }
            bought(list, "Bread", yesterday)
        }
        waitFor("Add an item")

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitUntilRead("Milk, then Bread", ::suggestions) { it == listOf("Milk", "Bread") }
    }

    @Test
    fun historyFirstWithoutOpenItems() {
        start {
            val list = chosen("shopping", "Shopping")
            bought(list, "Mustard", lastWeek)
            bought(list, "Mint", yesterday)
            item(list, "Milk")
        }
        waitFor("Milk")

        type("m")

        waitForSuggestions("Mint", "Mustard")
        assertFalse("Milk" in suggestions())
        assertTrue(suggestions().size > 2)
    }

    @Test
    fun aDoneItemWithoutItsTimeComesLast() {
        lateinit var list: LocalTaskList
        start {
            list = chosen("shopping", "Shopping")
            bought(list, "Bread", lastWeek)
            // Another client ticked it off without writing when.
            item(list, "Cider") {
                val todo = checkNotNull(VTodo.parse(checkNotNull(base))).apply { complete() }
                copy(base = todo.toIcs().lines().filterNot { it.startsWith("COMPLETED") }.joinToString("\r\n"))
            }
        }
        waitFor("Add an item")
        val cider = items(list).single { it.summary == "Cider" }
        assertTrue(cider.completed && cider.completedAt == null)

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitUntilRead("Bread, then Cider", ::suggestions) { it == listOf("Bread", "Cider") }
    }

    @Test
    fun openItemsAreLeftOut() {
        start {
            val list = chosen("shopping", "Shopping")
            (1..3).forEach { bought(list, "Milk", app.now - it * DAY, uid = "milk-$it") }
            bought(list, "Bread", lastWeek)
            item(list, "Milk")
        }
        waitFor("Milk")

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitUntilRead("Bread alone", ::suggestions) { it == listOf("Bread") }
    }

    @Test
    fun aWordOfTheName() {
        start { bought(chosen("shopping", "Shopping"), "Greek yoghurt", yesterday) }
        waitFor("Add an item")

        type("yo")

        waitForSuggestions("Greek yoghurt")
    }

    @Test
    fun choosingASuggestionWithAQuantity() {
        lateinit var list: LocalTaskList
        start { list = chosen("shopping", "Shopping") }
        waitFor("Add an item")

        type("2 mi")
        waitUntilRead("Milk suggested", ::suggestions) { "Milk" in it }
        composeRule.onNodeWithText("Milk").performClick()
        composeRule.waitForIdle()

        waitUntilRead("an item stored", { items(list) }) { it.isNotEmpty() }
        val milk = items(list).single()
        assertEquals("Milk", milk.summary)
        assertEquals("2", milk.quantity)
        assertEquals(listOf("Cold shelf"), milk.categories)
        assertEquals(0, count(hasText("2 mi")))
    }

    @Test
    fun tappingIntoTheField() {
        start {
            val list = chosen("shopping", "Shopping")
            bought(list, "Milk", yesterday, category = "Cold shelf")
            item(list, "Eggs")
        }
        waitFor("Eggs")
        assertHoldsFor("no suggestions before the field has focus") { suggestions().isEmpty() }

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitForSuggestions("Milk")
        // The cold shelf's symbol, which screen readers hear as the category, at the start of the row.
        val row = hasAnyAncestor(hasContentDescription(suggestionsLabel))
        assertEquals(1, count(row and hasContentDescription("Cold shelf")))
        // Directly above the field, below the items (spec "Suggestions above the field").
        val list = composeRule.onNode(hasContentDescription(suggestionsLabel)).getUnclippedBoundsInRoot()
        val field = composeRule.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        assertTrue("list ends at ${list.bottom}, field starts at ${field.top}", list.bottom <= field.top)
        assertTrue(top("Eggs") < list.top.value)
    }

    @Test
    fun mostLikelyBeforeTypingAndLeavingTheField() {
        start {
            val list = chosen("shopping", "Shopping")
            bought(list, "Butter", app.now - 14 * DAY)
            bought(list, "Bread", app.now - HOUR)
            item(list, "Eggs")
        }
        waitFor("Eggs")

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitForSuggestions("Bread", "Butter")
        composeRule.onAllNodes(isToggleable())[0].requestFocus()
        waitUntilRead("no suggestions", ::suggestions) { it.isEmpty() }
    }

    private companion object {
        const val HOUR = 60 * 60 * 1_000L
        const val DAY = 24 * HOUR
    }
}

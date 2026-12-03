package io.github.tycho991.kombu.ui.shopping

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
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

/** Tasks 3.1 to 3.4 of shopping-suggestions in English: group order, categories, reopening and suggestions. */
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

    private fun waitForChips(vararg first: String) {
        val wanted = first.toList()
        waitUntilRead("suggestions starting with $wanted", ::chips) { it.take(wanted.size) == wanted }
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

    // 3.4 Suggestions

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

        waitForChips("Mint", "Mustard")
        assertFalse("Milk" in chips())
        assertTrue(chips().size > 2)
        // Below the field and above the items (spec "Below the field").
        val row = composeRule.onNode(hasContentDescription(suggestionsLabel)).fetchSemanticsNode().positionInRoot.y
        assertTrue(composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().positionInRoot.y < row)
        assertTrue(row < top("Milk"))
    }

    @Test
    fun aWordOfTheName() {
        start { bought(chosen("shopping", "Shopping"), "Greek yoghurt", yesterday) }
        waitFor("Add an item")

        type("yo")

        waitForChips("Greek yoghurt")
    }

    @Test
    fun choosingASuggestionWithAQuantity() {
        lateinit var list: LocalTaskList
        start { list = chosen("shopping", "Shopping") }
        waitFor("Add an item")

        type("2 mi")
        waitUntilRead("Milk suggested", ::chips) { "Milk" in it }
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
    fun recentlyBoughtBeforeTypingAndGoneWithoutFocus() {
        start {
            val list = chosen("shopping", "Shopping")
            bought(list, "Butter", app.now - 14 * DAY)
            bought(list, "Bread", app.now - HOUR)
            item(list, "Eggs")
        }
        waitFor("Eggs")
        assertHoldsFor("no suggestions before the field has focus") { chips().isEmpty() }

        composeRule.onNode(hasSetTextAction()).requestFocus()

        waitForChips("Bread", "Butter")
        composeRule.onAllNodes(isToggleable())[0].requestFocus()
        waitUntilRead("no suggestions", ::chips) { it.isEmpty() }
    }

    private companion object {
        const val HOUR = 60 * 60 * 1_000L
        const val DAY = 24 * HOUR
    }
}

package io.github.tycho991.kombu.ui.shopping

import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.assertHoldsFor
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** The app opened on the shopping area with an in-memory database and a pretend list server. */
abstract class ShoppingTestBase {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    protected lateinit var app: TestApp

    /** Rebuilds the app's saved state, as a configuration change does; set by [start] with `restorable`. */
    protected lateinit var restoration: StateRestorationTester

    protected fun start(restorable: Boolean = false, prepare: TestApp.() -> Unit = {}) {
        // The motif on an empty list would draw a frame for every step of the test clock; these tests check the
        // list, not the motion, so animations are off as with "Remove animations" (design D5 of app-icon).
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        app = apps.create()
        runBlocking { app.shopping.setLastArea(Area.SHOPPING) }
        app.prepare()
        val content = @Composable { KombuTheme { KombuApp(app.dependencies) } }
        if (restorable) {
            restoration = StateRestorationTester(composeRule)
            restoration.setContent(content)
        } else {
            composeRule.setContent(content)
        }
        composeRule.waitForIdle()
    }

    /** A list on the server, already chosen on the device. */
    protected fun chosen(path: String, name: String, writable: Boolean = true): LocalTaskList = runBlocking {
        app.taskLists.choose(app.lists.add(path, name, writable))
    }

    /** A synced item [summary] in [list], as a sync downloads it. */
    protected fun item(
        list: LocalTaskList,
        summary: String,
        category: String? = null,
        quantity: String? = null,
        change: LocalTask.() -> LocalTask = { this },
    ): LocalTask = runBlocking {
        val uid = summary.lowercase().replace(' ', '-')
        val ics = VTodo.new(uid, summary, Clock.fixed(Instant.ofEpochMilli(app.now), ZoneOffset.UTC))
            .apply {
                if (category != null) categories = listOf(category)
                if (quantity != null) this.quantity = quantity
            }
            .toIcs()
        val task = LocalTask(
            listId = list.localId,
            href = "${list.href}$uid.ics",
            base = ics,
            baseEtag = "\"1\"",
            state = TaskState.SYNCED,
        )
        checkNotNull(app.taskStore.insert(task.change()))
    }

    /** Turns the synced [task] into a conflict, as a sync that finds it changed on both sides does. */
    protected fun turnIntoConflict(task: LocalTask): LocalTask = runBlocking {
        val conflict = task.copy(
            local = task.base,
            state = TaskState.CONFLICT,
            conflict = TaskConflict.BOTH_CHANGED,
            server = task.base,
            serverEtag = "\"2\"",
        )
        check(app.taskStore.replace(task, conflict)) { "${task.href} was not replaced" }
        conflict
    }

    /**
     * Opens the details of [task], named [name], turns it into a conflict as a sync would while they are open, and
     * saves a new name by closing the details (spec "Conflict while editing"); [opened] is a text the open details
     * show, such as the quantity heading. The caller checks the notice.
     */
    protected fun renameAfterAConflict(task: LocalTask, name: String, opened: String) {
        waitFor(name)
        composeRule.onNodeWithText(name).performClick()
        waitFor(opened)
        turnIntoConflict(task)
        composeRule.onNode(hasSetTextAction() and hasText(name)).performTextClearance()
        // The empty name field shows its label, "Name" in English and German.
        composeRule.onNode(hasSetTextAction() and hasText("Name", substring = true)).performTextInput("Hafermilch")
        closeDetails()
    }

    /**
     * Closes the open item details as swiping them away does, which stores them (spec "Layout of the item details"):
     * through the dismiss action the sheet's drag handle offers to screen readers.
     */
    protected fun closeDetails() {
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitForIdle()
    }

    /** Checks that the conflict item [name] kept its name and that nothing asked for a sync. */
    protected fun assertKeptAfterTheRefusal(list: LocalTaskList, name: String) {
        val stored = items(list).single()
        assertEquals(name to TaskState.CONFLICT, stored.summary to stored.state)
        assertFalse("a sync was asked for", "afterLocalChange" in app.sync.calls)
    }

    /** A synced item [summary] in [list] that was ticked off at [at], with its own [uid]. */
    protected fun bought(
        list: LocalTaskList,
        summary: String,
        at: Long,
        category: String? = null,
        quantity: String? = null,
        uid: String = summary.lowercase().replace(' ', '-'),
    ): LocalTask = item(list, summary, category, quantity) {
        val todo = checkNotNull(VTodo.parse(checkNotNull(base))).apply { complete(Instant.ofEpochMilli(at)) }
        copy(href = "${list.href}$uid.ics", base = todo.toIcs())
    }

    /**
     * The texts of the rows the suggestion list above the field has composed, from top to bottom: at least the visible
     * ones, perhaps one more just past the edge. So a check of the first few is safe, and a list with any suggestion
     * composes its first. A row without text, or with an empty one, still counts, as "<no text>", so that a check for
     * no suggestions cannot miss it.
     */
    protected fun suggestions(): List<String> = composeRule
        .onAllNodes(hasClickAction() and hasAnyAncestor(hasContentDescription(suggestionsLabel)))
        .fetchSemanticsNodes()
        .sortedBy { it.positionInRoot.y }
        .map { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty() }
        .map { text -> text.ifEmpty { "<no text>" } }

    /** The content description of the suggestion list in the test's language. */
    protected open val suggestionsLabel: String = "Suggestions"

    protected fun ics(uid: String, summary: String, done: Boolean = false, quantity: String? = null): String =
        VTodo.new(uid, summary, Clock.fixed(Instant.ofEpochMilli(app.now), ZoneOffset.UTC))
            .apply {
                if (done) complete()
                if (quantity != null) this.quantity = quantity
            }
            .toIcs()

    protected fun remoteList(path: String, name: String, writable: Boolean = true): TaskList = app.lists.add(
        path,
        name,
        writable,
    )

    /**
     * Waits until [condition] holds, and runs the main thread's queue before each check. Work that another thread
     * posts there, as a view model resuming after a store write, otherwise runs only when the screen happens to
     * change: `waitUntil` alone does not run it, and a check that waits for it, as for a sync call, times out.
     */
    protected fun waitUntil(what: String, timeoutMillis: Long = WAIT, condition: () -> Boolean) =
        composeRule.waitUntil(what, timeoutMillis) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }

    protected fun waitFor(text: String, substring: Boolean = false) = waitUntil("\"$text\" shown") {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitUntilGone(text: String) = waitUntil("\"$text\" gone") {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()
    }

    /**
     * Waits until [done] holds for what [read] returns; on a timeout, the failure names [what] and the last value. A
     * read that finds no single match, as single() does while the store holds no item or two, counts as not yet done.
     */
    protected fun <T> waitUntilRead(what: String, read: () -> T, done: (T) -> Boolean) {
        var last: Any? = null
        var failure: RuntimeException? = null
        try {
            waitUntil(what) {
                // Only the read is guarded: an error in [done] is the test's own and fails at once.
                val value = try {
                    read()
                } catch (e: NoSuchElementException) {
                    failure = e
                    last = e
                    return@waitUntil false
                } catch (e: IllegalArgumentException) {
                    failure = e
                    last = e
                    return@waitUntil false
                }
                failure = null
                last = value
                done(value)
            }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("Timed out waiting for $what; last read: $last", failure ?: timeout).apply {
                if (failure != null) addSuppressed(timeout)
            }
        }
    }

    /** Checks [condition] over a window; see [io.github.tycho991.kombu.ui.assertHoldsFor]. */
    protected fun assertHoldsFor(what: String, millis: Long = 500, condition: () -> Boolean) =
        composeRule.assertHoldsFor(what, millis, condition)

    /** Waits until local changes asked for a sync at least [count] times. */
    protected fun waitForSyncCalls(count: Int = 1) = waitUntilRead("$count sync calls after local changes", {
        app.sync.calls.toList()
    }) { calls -> calls.count { it == "afterLocalChange" } >= count }

    /** Opens "Manage lists" from the empty state or from the area menu. */
    protected fun openManageLists() {
        waitUntil("\"Manage lists\" or the area menu shown") {
            count(hasText("Manage lists")) > 0 || count(hasContentDescription("More options")) > 0
        }
        if (count(hasText("Manage lists")) == 0) {
            composeRule.onNode(hasContentDescription("More options")).performClick()
        }
        waitFor("Manage lists")
        composeRule.onAllNodes(hasText("Manage lists"))[0].performClick()
        composeRule.waitForIdle()
    }

    protected fun goBack() {
        composeRule.onNode(hasContentDescription("Back")).performClick()
        composeRule.waitForIdle()
    }

    protected fun count(matcher: SemanticsMatcher): Int = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    /**
     * The category the row of the item [name] announces through its badge (design D4 of shopping-list-layout): the
     * category itself, or the text for no category. The row merges its badge and its texts into one node.
     */
    protected fun categoryOf(name: String): String? = composeRule.onAllNodes(hasText(name))
        .fetchSemanticsNodes()
        .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.ContentDescription) != null }
        ?.config
        ?.getOrNull(SemanticsProperties.ContentDescription)
        ?.firstOrNull()

    /** Waits until the row of the item [name] announces [category]. */
    protected fun waitForCategory(name: String, category: String) =
        waitUntilRead("$name shown in $category", { categoryOf(name) }) { it == category }

    /** Checks that none of [categories] is shown as text: the groups have no headers (spec "Groups"). */
    protected fun assertNoGroupHeaders(vararg categories: String) = categories.forEach { category ->
        assertEquals("a header $category", 0, count(hasText(category)))
    }

    /** The top of the node with exactly [text], to compare positions on the screen. */
    protected fun top(text: String): Float =
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().first().positionInRoot.y

    /** A quantity as the list shows it: the unit is joined to the number by a no-break space. */
    protected fun shown(text: String): String = text.replace(' ', '\u00A0')

    /** The left edge of the node with exactly [text], to compare positions in a row. */
    protected fun left(text: String): Float =
        composeRule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().first().positionInRoot.x

    /** The right edge of the node with exactly [text], to compare the end of rows. */
    protected fun right(text: String): Float = composeRule.onAllNodes(hasText(text), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .first()
        .let { it.positionInRoot.x + it.size.width }

    protected fun items(list: LocalTaskList) = runBlocking { app.tasks.items(list.localId).first() }

    private companion object {
        const val WAIT = 5_000L
    }
}

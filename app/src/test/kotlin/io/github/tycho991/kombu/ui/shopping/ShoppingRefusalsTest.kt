package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.MainDispatcherRule
import io.github.tycho991.kombu.ui.TestApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

/**
 * Task 2.2 of atomic-item-edits: every edit of the shopping list that the store refuses becomes one notice with its
 * reason, stores nothing and asks for no sync (spec "Refused edits are pointed out", "Every shopping edit can be
 * refused"). The screen hides the controls once its state shows the new situation, so each case drives the race
 * directly: it lets the state read the item, stops the state's flow, changes the store as a sync would, and then
 * edits with what the screen still shows.
 */
// advanceTimeBy and runCurrent are the standard way to let the state's stop timeout pass on the test scheduler.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShoppingRefusalsTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private val apps = mutableListOf<TestApp>()

    @After
    fun tearDown() {
        apps.forEach(TestApp::close)
    }

    /** One case: a list `Einkauf` with the item [subject], the view model, and what its state showed. */
    private class Case(
        val app: TestApp,
        val list: LocalTaskList,
        val subject: LocalTask,
        val model: ShoppingListViewModel,
        val shown: ShoppingUiState,
    ) {
        fun item(name: String): ShoppingItem = (shown.groups.flatMap { it.items } + shown.bought).first {
            it.summary == name
        }
    }

    private fun todo(uid: String, summary: String, doneAt: Long?, now: Long): String =
        VTodo.new(uid, summary, Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC))
            .apply { if (doneAt != null) complete(Instant.ofEpochMilli(doneAt)) }
            .toIcs()

    /**
     * Runs one case: [summary] is on the list, open or done; [before] acts while the state is live, such as starting
     * a deletion; then the store is changed for [reason] and [act] edits. With [expected], the notice must name it;
     * without, no notice may appear. Either way the store keeps what the change for [reason] left, and no sync is
     * asked for. Returns the view model.
     */
    private suspend fun TestScope.case(
        reason: RefusalReason,
        expected: Refused?,
        summary: String = "Milch",
        done: Boolean = false,
        before: Case.() -> Unit = {},
        act: Case.() -> Unit,
    ): ShoppingListViewModel {
        val app = TestApp().also { apps += it }
        val list = app.taskLists.choose(app.lists.add("einkauf", "Einkauf"))
        val uid = summary.lowercase()
        val ics = todo(uid, summary, doneAt = if (done) app.now - DAY_MILLIS else null, now = app.now)
        val subject = checkNotNull(
            app.taskStore.insert(
                LocalTask(
                    listId = list.localId,
                    href = "${list.href}$uid.ics",
                    base = ics,
                    baseEtag = "\"1\"",
                    state = TaskState.SYNCED,
                ),
            ),
        )
        val model = main.track(
            ShoppingListViewModel(
                tasks = app.tasks,
                taskLists = app.taskLists,
                preferences = app.shopping,
                sync = app.sync,
                status = app.dependencies.taskStatus,
                catalogs = app.dependencies.catalogs,
                locale = Locale.GERMAN,
                clock = { app.now },
            ),
        )
        val shown = model.state.first { state ->
            state.editable && (state.groups.flatMap { it.items } + state.bought).any { it.summary == summary }
        }
        val case = Case(app, list, subject, model, shown)
        case.before()
        // The state's flow stops once nobody watches it; its value stays what the screen last showed.
        advanceTimeBy(STATE_STOP_MILLIS)
        runCurrent()
        cause(app, list, subject, reason)
        val stored = app.taskStore.tasks(list.localId)
        val changes = app.taskStore.localChangeSeq()

        case.act()

        if (expected != null) {
            assertEquals(expected, model.state.first { it.refused != null }.refused)
        } else {
            // Nothing signals that a deletion of a missing item has ended, so the state is watched over a window, in
            // which a notice would show at once.
            val notice = withContext(Dispatchers.Default) {
                withTimeoutOrNull(HOLD_MILLIS) { model.state.first { it.refused != null } }
            }
            assertNull(notice?.refused)
        }
        assertEquals(stored, app.taskStore.tasks(list.localId))
        assertEquals(changes, app.taskStore.localChangeSeq())
        assertFalse("a sync was asked for", "afterLocalChange" in app.sync.calls)
        return model
    }

    /** Changes the store as a sync that finds [reason] would. */
    private suspend fun cause(app: TestApp, list: LocalTaskList, subject: LocalTask, reason: RefusalReason) {
        val changed = when (reason) {
            RefusalReason.CONFLICT -> app.taskStore.replace(
                subject,
                subject.copy(
                    local = subject.base,
                    state = TaskState.CONFLICT,
                    conflict = TaskConflict.BOTH_CHANGED,
                    server = subject.base,
                    serverEtag = "\"2\"",
                ),
            )

            RefusalReason.READ_ONLY -> app.taskStore.replaceList(list, list.copy(writable = false))

            RefusalReason.LIST_GONE -> app.taskStore.replaceList(list, list.copy(state = TaskListState.GONE))

            RefusalReason.NOT_FOUND -> app.taskStore.remove(subject)
        }
        assertTrue("the store did not change for $reason", changed)
    }

    @Test
    fun tickingOffOrOpeningAgainIsRefusedForEveryReason() = runTest {
        RefusalReason.entries.forEach { reason ->
            case(reason, Refused("Milch", reason)) { model.toggle(item("Milch")) }
            case(reason, Refused("Brot", reason), summary = "Brot", done = true) { model.toggle(item("Brot")) }
        }
    }

    @Test
    fun savingTheDetailsIsRefusedForEveryReason() = runTest {
        RefusalReason.entries.forEach { reason ->
            case(reason, Refused("Milch", reason)) {
                model.save(item("Milch"), ItemValues("Milch", null, null), ItemValues("Hafermilch", "Kühlregal", "2"))
            }
        }
    }

    @Test
    fun addingANewItemIsRefusedInAReadOnlyOrGoneList() = runTest {
        listOf(RefusalReason.READ_ONLY, RefusalReason.LIST_GONE).forEach { reason ->
            case(reason, Refused("Butter", reason)) { assertTrue(model.add("Butter")) }
        }
    }

    @Test
    fun reusingAnItemBoughtBeforeIsRefusedForEveryReason() = runTest {
        RefusalReason.entries.forEach { reason ->
            case(reason, Refused("Brot", reason), summary = "Brot", done = true) { assertTrue(model.add("2 Brot")) }
        }
    }

    @Test
    fun addingAQuantityToAnItemOnTheListIsRefusedForEveryReason() = runTest {
        RefusalReason.entries.forEach { reason ->
            case(
                reason,
                Refused("Milch", reason),
                before = { assertFalse(model.add("Milch")) },
            ) { model.endDuplicate(added = true) }
        }
    }

    @Test
    fun aDeletionWhoseUndoTimeEndsIsRefusedInAConflictOrAReadOnlyOrGoneList() = runTest {
        listOf(RefusalReason.CONFLICT, RefusalReason.READ_ONLY, RefusalReason.LIST_GONE).forEach { reason ->
            case(reason, Refused("Milch", reason), before = { model.delete(item("Milch")) }) {
                model.endDeletion(undone = false)
            }
        }
    }

    @Test
    fun deletingAnItemThatIsGoneShowsNoNotice() = runTest {
        case(RefusalReason.NOT_FOUND, expected = null, before = { model.delete(item("Milch")) }) {
            model.endDeletion(undone = false)
        }
    }

    @Test
    fun anEndedNoticeIsCleared() = runTest {
        val model = case(RefusalReason.READ_ONLY, Refused("Milch", RefusalReason.READ_ONLY)) {
            model.toggle(item("Milch"))
        }

        model.endRefusal(Refused("Milch", RefusalReason.READ_ONLY))

        // The state last showed the notice, so this waits for the state after it.
        assertNull(model.state.first { it.refused == null }.refused)
    }

    @Test
    fun endingAnEarlierNoticeKeepsANewerOne() = runTest {
        val model = case(RefusalReason.READ_ONLY, Refused("Milch", RefusalReason.READ_ONLY)) {
            model.toggle(item("Milch"))
        }

        model.endRefusal(Refused("Brot", RefusalReason.READ_ONLY))

        val notice = withContext(Dispatchers.Default) {
            withTimeoutOrNull(HOLD_MILLIS) { model.state.first { it.refused == null } }
        }
        assertNull(notice)
        assertEquals(Refused("Milch", RefusalReason.READ_ONLY), model.state.value.refused)
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1_000L

        /** Longer than the state's stop timeout in ShoppingListViewModel. */
        const val STATE_STOP_MILLIS = 6_000L

        const val HOLD_MILLIS = 500L
    }
}

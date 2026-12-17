package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.effort
import io.github.tycho991.kombu.caldavclient.interval
import io.github.tycho991.kombu.caldavclient.setDueDate
import io.github.tycho991.kombu.chores.ChoreInterval
import io.github.tycho991.kombu.chores.Effort
import io.github.tycho991.kombu.chores.IntervalUnit
import io.github.tycho991.kombu.data.tasks.ChoreListResult
import io.github.tycho991.kombu.data.tasks.ChoreValues
import io.github.tycho991.kombu.data.tasks.EditResult
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The app opened on the household area with an in-memory database and a pretend task server, on Wednesday
 * 2026-12-02, 10:00 in Berlin, as the plan tests.
 */
abstract class HouseholdTestBase : PlanTestBase() {
    protected val today: LocalDate = wednesday
    protected val weekly = ChoreInterval(1, IntervalUnit.WEEKS)
    protected val fourDays = ChoreInterval(4, IntervalUnit.DAYS)

    /** A task list on the server, chosen as the chore list on the device. */
    protected fun TestApp.choreList(
        name: String = "Haushalt",
        path: String = name.lowercase(),
        writable: Boolean = true,
    ): LocalTaskList = runBlocking {
        (choreLists.choose(lists.add(path, name, writable)) as ChoreListResult.Chosen).list
    }

    /** A chore added on the device, as the chore sheet adds it. */
    protected fun TestApp.chore(
        list: LocalTaskList,
        name: String,
        room: String?,
        due: LocalDate,
        interval: ChoreInterval = weekly,
        effort: Effort = Effort.MEDIUM,
    ): Long = runBlocking {
        (chores.add(list.localId, ChoreValues(name, room, interval, effort, due)) as EditResult.Done).localId
    }

    /** A synced chore, as another device uploaded it. */
    protected fun TestApp.syncedChore(
        list: LocalTaskList,
        uid: String,
        name: String,
        room: String?,
        due: LocalDate,
        interval: ChoreInterval = weekly,
    ): Long = synced(
        list,
        uid,
        VTodo.new(uid, name, clock()).apply {
            categories = listOfNotNull(room)
            this.interval = interval.format()
            effort = Effort.MEDIUM.format()
            setDueDate(due, ZoneOffset.UTC)
        },
    )

    /** A synced task without an interval, as another app writes it. */
    protected fun TestApp.oneOff(list: LocalTaskList, uid: String, name: String, room: String?): Long =
        synced(list, uid, VTodo.new(uid, name, clock()).apply { categories = listOfNotNull(room) })

    protected fun TestApp.synced(list: LocalTaskList, uid: String, todo: VTodo): Long = runBlocking {
        checkNotNull(
            taskStore.insert(
                LocalTask(
                    listId = list.localId,
                    href = "${list.href}$uid.ics",
                    base = todo.toIcs(),
                    baseEtag = "\"1\"",
                    state = TaskState.SYNCED,
                ),
            ),
        ).localId
    }

    /** Replaces the stored task [localId] by [change] of it, as a sync would. */
    protected fun TestApp.update(localId: Long, change: (LocalTask) -> LocalTask) = runBlocking {
        val task = checkNotNull(tasks.task(localId))
        check(taskStore.replace(task, change(task)))
    }

    /** The shown version of the task [localId]. */
    protected fun todo(localId: Long): VTodo? = runBlocking { app.tasks.task(localId) }?.shown?.let { VTodo.parse(it) }

    /** The tasks of the chore list on the device. */
    protected fun tasks(): List<LocalTask> = runBlocking {
        val list = app.choreLists.list().first() ?: return@runBlocking emptyList()
        app.taskStore.tasks(list.localId)
    }

    protected fun TestApp.clock(): Clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)

    protected fun count(matcher: SemanticsMatcher): Int {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(matcher).fetchSemanticsNodes().size
    }

    /** A tile that offers the accessibility action [label] (design D4 of room-tiles). */
    protected fun hasAction(label: String): SemanticsMatcher = SemanticsMatcher("has the action $label") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == label }
    }

    /** Ticks off the chore [name] in the open room through its accessibility action, as a screen reader does. */
    protected fun tick(name: String) {
        val label = "Mark “$name” as done"
        waitUntil("the action $label") { count(hasAction(label)) > 0 }
        composeRule.runOnIdle {
            val node = composeRule.onNode(hasAction(label)).fetchSemanticsNode()
            node.config[SemanticsActions.CustomActions].single { it.label == label }.action()
        }
    }

    protected fun waitUntil(what: String, millis: Long = WAIT, condition: () -> Boolean) {
        try {
            composeRule.waitUntil(millis) { condition() }
        } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Timed out waiting until $what", timeout)
        }
    }

    protected fun gone(text: String): Boolean = count(hasText(text)) == 0

    protected companion object {
        const val WAIT = 5_000L
    }
}

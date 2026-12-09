package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Task 4.2 of household-chores: the purpose of a list, choosing and changing the chore list, and the shopping queries
 * that leave the chore list out (spec household-chores "Choosing the chore list" and "Changing the chore list asks
 * first", spec task-sync "Choosing task lists").
 */
@RunWith(RobolectricTestRunner::class)
class ChoreListRepositoryTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)
    private var online = true
    private val created = mutableListOf<String>()

    private fun remote(path: String, name: String = path.replaceFirstChar { it.uppercase() }) = TaskList(
        "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
        name,
        null,
        "ctag",
        null,
        true,
    )

    private val einkauf = remote("einkauf")
    private val haushalt = remote("haushalt")
    private val putzen = remote("putzen")

    private val api = object : TaskListsApi {
        override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
            if (online) NextcloudResult.Success(listOf(einkauf, haushalt, putzen)) else offline()

        override suspend fun createTaskList(name: String): NextcloudResult<TaskList> {
            if (!online) return offline()
            created += name
            return NextcloudResult.Success(remote(name.lowercase(), name))
        }

        private fun offline() = NextcloudResult.Failure(NextcloudError.Unreachable)
    }
    private val chores = ChoreListRepository(database, api)
    private val lists = TaskListRepository(database, api)
    private val tasks = TaskRepository(database, taskClock)

    @After
    fun close() {
        database.close()
    }

    private suspend fun chosen(result: ChoreListResult): LocalTaskList = (result as ChoreListResult.Chosen).list

    @Test
    fun choosingASharedList() = runTest {
        val list = chosen(chores.choose(haushalt))

        assertEquals(TaskListPurpose.CHORES, list.purpose)
        assertEquals(list, chores.list().first())
        assertEquals(emptyList<LocalTaskList>(), lists.lists().first())
        assertEquals(listOf(list), store.lists())
    }

    @Test
    fun aShoppingListIsNotOffered() = runTest {
        lists.choose(einkauf)
        chores.choose(haushalt)

        val available = (chores.availableLists() as NextcloudResult.Success).value.associateBy { it.list.name }
        assertEquals(TaskListPurpose.SHOPPING, available.getValue("Einkauf").usedFor)
        assertEquals(true, available.getValue("Einkauf").chosen)
        assertEquals(TaskListPurpose.CHORES, available.getValue("Haushalt").usedFor)
        assertEquals(false, available.getValue("Haushalt").chosen)
        assertNull(available.getValue("Putzen").usedFor)
        assertEquals(ChoreListResult.UsedForShopping, chores.choose(einkauf))
        assertEquals(TaskListPurpose.SHOPPING, lists.lists().first().single().purpose)
    }

    @Test
    fun choosingOffline() = runTest {
        online = false
        assertEquals(NextcloudResult.Failure(NextcloudError.Unreachable), chores.availableLists())
        assertEquals(ChoreListResult.Failed(NextcloudError.Unreachable), chores.create("Haushalt"))
        assertNull(chores.list().first())
    }

    @Test
    fun creatingAList() = runTest {
        val list = chosen(chores.create("Haushalt"))

        assertEquals(listOf("Haushalt"), created)
        assertEquals(TaskListPurpose.CHORES, list.purpose)
    }

    @Test
    fun choosingTheChoreListAgainChangesNothing() = runTest {
        val list = chosen(chores.choose(haushalt))
        assertEquals(list, chosen(chores.choose(haushalt)))
    }

    @Test
    fun changingWithPendingChangesAsksFirst() = runTest {
        val old = chosen(chores.choose(haushalt))
        tasks.create(old.localId, "Clean the sink")
        tasks.create(old.localId, "Hoover the hall")

        assertEquals(ChoreListResult.NeedsConfirmation(2), chores.choose(putzen))
        assertEquals(old, chores.list().first())
        assertEquals(ChoreListResult.NeedsConfirmation(2), chores.create("Neu"))
        assertTrue(created.isEmpty())

        val new = chosen(chores.choose(putzen, confirmed = true))
        assertEquals(listOf(new), store.lists())
        assertEquals(emptyList<LocalTask>(), store.tasks(old.localId))
    }

    @Test
    fun changingWithoutPendingChangesKeepsOneChoreList() = runTest {
        chores.choose(haushalt)
        val new = chosen(chores.choose(putzen))

        assertEquals(listOf(new), store.lists().filter { it.purpose == TaskListPurpose.CHORES })
    }

    @Test
    fun stoppingAsksFirstWithPendingChanges() = runTest {
        val list = chosen(chores.choose(haushalt))
        tasks.create(list.localId, "Clean the sink")

        assertEquals(StopResult.NeedsConfirmation(1), chores.stopUsing())
        assertEquals(list, chores.list().first())
        assertEquals(StopResult.Stopped, chores.stopUsing(confirmed = true))
        assertNull(chores.list().first())
        assertEquals(StopResult.Stopped, chores.stopUsing())
    }

    @Test
    fun theChoreListIsLeftOutOfTheShoppingQueries() = runTest {
        val shopping = lists.choose(einkauf)
        val choreList = chosen(chores.choose(haushalt))
        tasks.create(shopping.localId, "Milch")
        tasks.create(choreList.localId, "Clean the sink")

        assertEquals(listOf("Milch"), tasks.items(null).first().map { it.summary })
        assertEquals(listOf(shopping), lists.lists().first())
        assertEquals(listOf(choreList), lists.lists(TaskListPurpose.CHORES).first())
        assertEquals(
            setOf(shopping.localId, choreList.localId),
            lists.status().first().lists.map { it.list.localId }.toSet(),
        )
    }

    @Test
    fun choosingTheChoreListForShoppingKeepsItAChoreList() = runTest {
        val choreList = chosen(chores.choose(haushalt))
        assertEquals(choreList, lists.choose(haushalt))
        assertEquals(emptyList<LocalTaskList>(), lists.lists().first())
    }
}

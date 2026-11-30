package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.data.recipes.ImageStore
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.tasks.db.TaskSyncStatusEntity
import io.github.tycho991.kombu.data.tasks.db.problemOrNull
import io.github.tycho991.kombu.data.tasks.db.toEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Task 2.2 of task-sync: the engine's store writes only over what it read. */
@RunWith(RobolectricTestRunner::class)
class RoomTaskStoreTest {
    private val database = inMemoryDatabase()
    private val store = RoomTaskStore(database)

    @After
    fun close() {
        database.close()
    }

    private suspend fun list(): LocalTaskList {
        val localId = database.taskListDao().insert(taskList().toEntity())
        return store.lists().single { it.localId == localId }
    }

    @Test
    fun insertsTasksOnlyIntoExistingListsAndFreeAddresses() = runTest {
        val list = list()

        val stored = store.insert(synced(list.localId, "a", "Milch"))
        val again = store.insert(synced(list.localId, "a", "Milch"))
        val orphan = store.insert(synced(list.localId + 1, "b", "Brot"))

        assertEquals(listOf(stored), store.tasks(list.localId))
        assertNull(again)
        assertNull(orphan)
    }

    @Test
    fun replacesAndRemovesOnlyWhatWasRead() = runTest {
        val list = list()
        val read = checkNotNull(store.insert(synced(list.localId, "a", "Milch")))
        val edited = read.copy(local = completed(read.base!!), state = TaskState.CHANGED)
        assertTrue(store.replace(read, edited))

        assertFalse(store.replace(read, read.copy(baseEtag = "\"a-2\"")))
        assertFalse(store.remove(read))
        assertEquals(listOf(edited), store.tasks(list.localId))
        assertTrue(store.remove(edited))
        assertTrue(store.tasks(list.localId).isEmpty())
    }

    @Test
    fun replacesListsOnlyOverWhatWasRead() = runTest {
        val list = list()
        val renamed = list.copy(name = "Wocheneinkauf", ctag = "1")

        assertTrue(store.replaceList(list, renamed))
        assertFalse(store.replaceList(list, list.copy(writable = false)))
        assertEquals(listOf(renamed), store.lists())
    }

    @Test
    fun pendingTasksComeOldestFirst() = runTest {
        val list = list()
        everyState(list.localId).forEach { store.insert(it) }

        val pending = store.pending()

        val states = listOf(TaskState.CREATED, TaskState.CHANGED, TaskState.DELETED, TaskState.CHANGED)
        assertEquals(states, pending.map { it.state })
        assertEquals(TaskUploadError.READ_ONLY, pending.last().uploadError)
    }

    @Test
    fun recordsSuccessAndProblems() = runTest {
        val status = database.taskSyncStatusDao()

        store.recordProblem(SyncProblem.ServerError(503))
        assertEquals(SyncProblem.ServerError(503), status.get()?.problemOrNull())
        store.recordProblem(SyncProblem.Offline)
        assertEquals(SyncProblem.Offline, status.get()?.problemOrNull())
        store.recordSuccess(42)

        assertEquals(TaskSyncStatusEntity(lastSuccessAt = 42), status.get())
        assertEquals(0L, store.localChangeSeq())
    }

    @Test
    fun theRecipeRepositoryHoldsTheAccountWideCredentialsFlag() = runTest {
        val credentials: CredentialsState =
            RecipeRepository(database, ImageStore(File(RuntimeEnvironment.getApplication().filesDir, "images")))

        assertFalse(credentials.credentialsRejected())
        credentials.rejectCredentials()
        assertTrue(credentials.credentialsRejected())
        (credentials as RecipeRepository).credentialsAccepted()
        assertFalse(credentials.credentialsRejected())
    }
}

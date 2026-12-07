package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.RunResult
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.SyncRunner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 3.3 of task-sync: one lock and one run for recipes and tasks, with separate problems (design D9). */
class SyncRunnerTest : TaskSyncTestBase() {
    @Test
    fun aMissingCookbookDoesNotStopTheTaskSync() = runTest {
        val (path, _) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        val runner = SyncRunner({ SyncResult.Failed(SyncProblem.CookbookMissing) }, engine, { SyncResult.Success })

        val result = runner.run()

        assertEquals(
            RunResult(SyncResult.Failed(SyncProblem.CookbookMissing), SyncResult.Success, SyncResult.Success),
            result,
        )
        assertTrue(store.task("Eier") != null)
    }

    @Test
    fun theTaskStatusRecordsAnOfflineAttemptAndKeepsTheLastSuccess() = runTest {
        val (path, _) = shared()
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        sync()
        edit(checkNotNull(store.task("Milch"))) { complete() }
        server.drop()

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.Offline), result)
        assertEquals(SyncProblem.Offline, store.problem)
        assertEquals(7_000L, store.lastSuccessAt)
        assertEquals(1, store.all.count { it.state == TaskState.CHANGED })
    }

    @Test
    fun withoutSyncKeepsRunsOutAndRunsWaitForEachOther() = runBlocking {
        val inside = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val runner = SyncRunner(
            recipes = {
                order += "recipes"
                SyncResult.Success
            },
            tasks = {
                order += "tasks"
                SyncResult.Success
            },
            meals = {
                order += "meals"
                SyncResult.Success
            },
        )

        val blocked = async(Dispatchers.IO) {
            runner.withoutSync {
                inside.complete(Unit)
                release.await()
                order += "logout"
            }
        }
        inside.await()
        val run = async(Dispatchers.IO) { runner.run() }
        release.complete(Unit)
        withTimeout(5_000) { blocked.await() }

        assertEquals(
            RunResult(SyncResult.Success, SyncResult.Success, SyncResult.Success),
            withTimeout(5_000) { run.await() },
        )
        assertEquals(listOf("logout", "recipes", "tasks", "meals"), order)
    }
}

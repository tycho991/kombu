package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.RunResult
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.SyncRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Task 3.3 of meal-plan: the meal sync is the third job of the one runner (design D6). */
class MealSyncRunnerTest : MealSyncTestBase() {
    @Test
    fun aMissingCookbookDoesNotStopTheMealSync() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        val runner = SyncRunner({ SyncResult.Failed(SyncProblem.CookbookMissing) }, { SyncResult.Success }, engine)

        val result = runner.run()

        assertEquals(
            RunResult(SyncResult.Failed(SyncProblem.CookbookMissing), SyncResult.Success, SyncResult.Success),
            result,
        )
        assertNotNull(store.meal("Linsensuppe"))
    }

    @Test
    fun rejectedCredentialsOfAnEarlierEngineStopTheMealSync() = runTest {
        plan()
        val runner = SyncRunner(
            {
                credentialsState.rejectCredentials()
                SyncResult.Failed(SyncProblem.CredentialsRejected)
            },
            { SyncResult.Failed(SyncProblem.CredentialsRejected) },
            engine,
        )
        val before = server.log.size

        val result = runner.run()

        assertEquals(SyncResult.Failed(SyncProblem.CredentialsRejected), result.meals)
        assertEquals(before, server.log.size)
        assertEquals(SyncProblem.CredentialsRejected, store.problem)
    }

    @Test
    fun withoutAPlanCalendarTheMealSyncSucceeds() = runTest {
        val runner = SyncRunner({ SyncResult.Success }, { SyncResult.Success }, engine)

        assertEquals(RunResult(SyncResult.Success, SyncResult.Success, SyncResult.Success), runner.run())
    }

    @Test
    fun theMealStatusRecordsAnOfflineAttemptAndKeepsTheLastSuccess() = runTest {
        val (path, _) = plan()
        server.putObject(path, "suppe.ics", ics("suppe", "Linsensuppe", "2026-12-04T18:30"))
        sync()
        val success = store.lastSuccessAt
        edit(checkNotNull(store.meal("Linsensuppe"))) { setServings(3, "3 Portionen") }
        server.drop()

        val result = SyncRunner({ SyncResult.Success }, { SyncResult.Success }, engine).run()

        assertEquals(SyncResult.Failed(SyncProblem.Offline), result.meals)
        assertEquals(SyncProblem.Offline, store.problem)
        assertEquals(success, store.lastSuccessAt)
        assertEquals(1, store.all.count { it.state == TaskState.CHANGED })
    }

    @Test
    fun threeEnginesRunUnderOneLock() = runBlocking {
        val running = AtomicInteger()
        val overlaps = AtomicInteger()
        val job = {
            if (running.incrementAndGet() > 1) overlaps.incrementAndGet()
            Thread.sleep(20)
            running.decrementAndGet()
            SyncResult.Success
        }
        val runner = SyncRunner({ job() }, { job() }, { job() })

        val results = List(3) { async(Dispatchers.IO) { runner.run() } }.awaitAll()

        assertTrue(results.all { it == RunResult(SyncResult.Success, SyncResult.Success, SyncResult.Success) })
        assertEquals(0, overlaps.get())
    }
}

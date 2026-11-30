package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.data.tasks.TaskUploadError
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 3.2 of task-sync: pending changes are uploaded without overwriting, and merged per property (D6, D7). */
class TaskPushTest : TaskSyncTestBase() {
    /** A list with the task `Milch`, synced once. */
    private suspend fun milch(): Pair<String, LocalTask> {
        val (path, _) = shared()
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        sync()
        return path to checkNotNull(store.task("Milch"))
    }

    private fun created(listId: Long, path: String, uid: String, summary: String): LocalTask = store.add(
        LocalTask(
            listId = listId,
            href = href(path, uid),
            local = ics(uid, summary),
            state = TaskState.CREATED,
            localChangeAt = 2,
        ),
    )

    /** Another member changes the server's task [uid] in [path]. */
    private fun elsewhere(path: String, uid: String, change: VTodo.() -> Unit): String {
        val todo = checkNotNull(onServer(path, uid)).apply(change)
        return server.putObject(path, "$uid.ics", todo.toIcs())
    }

    @Test
    fun everyPendingChangeIsUploadedWhenTheNetworkReturns() = runTest {
        val (path, list) = shared()
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        server.putObject(path, "brot.ics", ics("brot", "Brot"))
        sync()
        edit(checkNotNull(store.task("Milch"))) { complete() }
        edit(checkNotNull(store.task("Brot"))) { complete() }
        created(list.localId, path, "eier", "Eier")

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(3, requests.count { it.startsWith("PUT") })
        assertTrue(store.all.all { it.state == TaskState.SYNCED && it.local == null })
        assertEquals(TaskStatus.COMPLETED, onServer(path, "milch")?.status)
        assertEquals("Eier", onServer(path, "eier")?.summary)
        assertEquals(etagOnServer(path, "eier"), store.task("Eier")?.baseEtag)
    }

    @Test
    fun tickedOffHereAndRenamedThereKeepsBoth() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        elsewhere(path, "milch") { summary = "Hafermilch" }

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        val merged = checkNotNull(onServer(path, "milch"))
        assertEquals("Hafermilch" to TaskStatus.COMPLETED, merged.summary to merged.status)
        val stored = checkNotNull(store.task("Hafermilch"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "milch"), stored.state to stored.baseEtag)
    }

    @Test
    fun tickedOffOnBothSidesIsNoConflict() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        elsewhere(path, "milch") { complete() }

        sync()

        val stored = checkNotNull(store.task("Milch"))
        assertEquals(TaskState.SYNCED, stored.state)
        assertEquals(TaskStatus.COMPLETED, onServer(path, "milch")?.status)
    }

    @Test
    fun renamedDifferentlyOnBothSidesBecomesAConflict() = runTest {
        val (path, task) = milch()
        edit(task) { summary = "Vollmilch" }
        val etag = elsewhere(path, "milch") { summary = "Hafermilch" }
        val puts = server.puts.size

        sync()

        val stored = checkNotNull(store.task("Vollmilch"))
        assertEquals(TaskState.CONFLICT to TaskConflict.BOTH_CHANGED, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
        assertEquals("Hafermilch", stored.server?.let { VTodo.parse(it)?.summary })
        assertEquals(puts, server.puts.size)
        assertEquals("Hafermilch", onServer(path, "milch")?.summary)
    }

    @Test
    fun aReminderSurvivesTickingOff() = runTest {
        val (path, _) = shared()
        val alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT15M\r\nEND:VALARM\r\nEND:VTODO"
        server.putObject(path, "milch.ics", ics("milch", "Milch").replace("END:VTODO", alarm))
        sync()
        edit(checkNotNull(store.task("Milch"))) { complete() }

        sync()

        val written = server.stored.getValue(path).objects.getValue("milch.ics").ics
        assertTrue(written.contains("TRIGGER:-PT15M"))
        assertEquals(TaskStatus.COMPLETED, onServer(path, "milch")?.status)
    }

    @Test
    fun aListSharedReadOnlyKeepsTheChangeAndOtherListsSync() = runTest {
        val (path, task) = milch()
        val (other, otherList) = shared("Drogerie")
        edit(task) { complete() }
        created(otherList.localId, other, "seife", "Seife")
        server.stored.getValue(path).writable = false

        val (result, _) = sync()

        assertEquals(SyncResult.Success, result)
        val stored = checkNotNull(store.task("Milch"))
        assertEquals(TaskState.CHANGED to TaskUploadError.READ_ONLY, stored.state to stored.uploadError)
        assertEquals(false, store.list(stored.listId)?.writable)
        assertEquals(TaskStatus.NEEDS_ACTION, onServer(path, "milch")?.status ?: TaskStatus.NEEDS_ACTION)
        assertEquals("Seife", onServer(other, "seife")?.summary)
    }

    @Test
    fun aReadOnlyAnswerDuringThePushMarksTheList() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        server.fail(403) { isPut(it) }

        sync()

        val stored = checkNotNull(store.task("Milch"))
        assertEquals(TaskUploadError.READ_ONLY, stored.uploadError)
        assertEquals(false, store.list(stored.listId)?.writable)
        assertEquals(TaskStatus.NEEDS_ACTION, onServer(path, "milch")?.status ?: TaskStatus.NEEDS_ACTION)
    }

    @Test
    fun theNetworkLostDuringThePushLeavesEveryTaskWholeOrAsItWas() = runTest {
        val (path, _) = shared()
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        server.putObject(path, "brot.ics", ics("brot", "Brot"))
        sync()
        val milch = checkNotNull(store.task("Milch"))
        val brot = checkNotNull(store.task("Brot"))
        edit(milch) { complete() }
        edit(brot) { complete() }
        server.drop { isPut(it) && it.url.encodedPath.endsWith("brot.ics") }

        val (result, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.Offline), result)
        assertEquals(TaskState.SYNCED, store.task("Milch")?.state)
        assertEquals(TaskState.CHANGED, store.task("Brot")?.state)
        assertEquals(SyncProblem.Offline, store.problem)
        server.heal()
        sync()
        assertEquals(TaskStatus.COMPLETED, onServer(path, "brot")?.status)
    }

    @Test
    fun aCreateWhoseAnswerWasLostIsAdopted() = runTest {
        val (path, list) = shared()
        val sent = created(list.localId, path, "eier", "Eier")
        server.putObject(path, "eier.ics", checkNotNull(sent.local))

        sync()

        val stored = checkNotNull(store.task("Eier"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "eier"), stored.state to stored.baseEtag)
        assertEquals(1, server.stored.getValue(path).objects.size)
    }

    @Test
    fun aCreateAtATakenAddressWithOtherContentIsAConflict() = runTest {
        val (path, list) = shared()
        created(list.localId, path, "eier", "Eier")
        var etag = ""
        // Another member creates a task at the same address after the pull, so that the push meets it.
        store.duringPush = { etag = server.putObject(path, "eier.ics", ics("eier", "Bio-Eier")) }

        sync()

        val stored = checkNotNull(store.byHref(href(path, "eier")))
        assertEquals(TaskState.CONFLICT to TaskConflict.BOTH_CHANGED, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
    }

    @Test
    fun aWriteAnsweredWithoutETagReadsTheServerVersion() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        rewrite = { request, response ->
            if (isPut(request)) response.newBuilder().removeHeader("ETag").build() else response
        }

        sync()

        val stored = checkNotNull(store.task("Milch"))
        assertEquals(TaskState.SYNCED to etagOnServer(path, "milch"), stored.state to stored.baseEtag)
    }

    @Test
    fun aTaskChangedHereAndGoneOnTheServerDuringThePushIsAConflict() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        server.fail(404) { isPut(it) }

        sync()

        val stored = checkNotNull(store.task("Milch"))
        assertEquals(TaskState.CONFLICT to TaskConflict.DELETED_ON_SERVER, stored.state to stored.conflict)
        assertTrue(onServer(path, "milch") != null)
    }

    @Test
    fun aServerThatMovesAgainDuringTheMergeKeepsTheMergedChangePending() = runTest {
        val (path, task) = milch()
        edit(task) { complete() }
        elsewhere(path, "milch") { summary = "Hafermilch" }
        var puts = 0
        rewrite = { request, response ->
            if (isPut(request) && ++puts == 2) {
                elsewhere(path, "milch") { categories = listOf("Kühlregal") }
                response.newBuilder().code(412).removeHeader("ETag").build()
            } else {
                response
            }
        }

        sync()
        val pending = checkNotNull(store.task("Hafermilch"))
        assertEquals(TaskState.CHANGED, pending.state)
        rewrite = { _, response -> response }
        sync()

        val merged = checkNotNull(onServer(path, "milch"))
        assertEquals("Hafermilch" to TaskStatus.COMPLETED, merged.summary to merged.status)
        assertEquals(listOf("Kühlregal"), merged.categories)
        assertEquals(TaskState.SYNCED, store.task("Hafermilch")?.state)
    }

    @Test
    fun deletingWaitsForAServerThatChangedTheTask() = runTest {
        val (path, task) = milch()
        store.edit(task, task.copy(state = TaskState.DELETED, localChangeAt = 3))
        val etag = elsewhere(path, "milch") { summary = "Bio-Eier" }

        val (_, requests) = sync()

        val stored = checkNotNull(store.byHref(task.href))
        assertEquals(TaskState.CONFLICT to TaskConflict.CHANGED_ON_SERVER_DELETED_HERE, stored.state to stored.conflict)
        assertEquals(etag, stored.serverEtag)
        assertTrue(onServer(path, "milch") != null)
        assertEquals(1, requests.count { it.startsWith("DELETE") })
    }

    @Test
    fun deletingSucceedsAndANewETagWithTheSameContentIsNoChange() = runTest {
        val (path, task) = milch()
        server.putObject(path, "milch.ics", checkNotNull(onServer(path, "milch")).toIcs())
        store.edit(task, task.copy(state = TaskState.DELETED, localChangeAt = 3))
        server.putObject(path, "brot.ics", ics("brot", "Brot"))
        sync()
        val brot = checkNotNull(store.task("Brot"))
        store.edit(brot, brot.copy(state = TaskState.DELETED, localChangeAt = 4))

        sync()

        assertNull(store.byHref(task.href))
        assertNull(store.task("Brot"))
        assertTrue(server.stored.getValue(path).objects.isEmpty())
    }

    @Test
    fun aDeletionOfATaskAlreadyGoneOnTheServerIsDone() = runTest {
        val (path, task) = milch()
        store.edit(task, task.copy(state = TaskState.DELETED, localChangeAt = 3))
        server.fail(404) { it.method == "DELETE" }

        sync()

        assertNull(store.byHref(task.href))
        assertTrue(onServer(path, "milch") != null)
    }

    @Test
    fun aChangeMadeDuringTheRunIsUploadedInTheSameRun() = runTest {
        val (path, task) = milch()
        edit(task) { summary = "Hafermilch" }
        store.duringPush = { edit(checkNotNull(store.task("Hafermilch"))) { complete() } }

        sync()

        val stored = checkNotNull(store.task("Hafermilch"))
        assertEquals(TaskState.SYNCED, stored.state)
        assertEquals(TaskStatus.COMPLETED, onServer(path, "milch")?.status)
    }

    @Test
    fun rejectedCredentialsStopTheSyncAndAreRemembered() = runTest {
        val (_, task) = milch()
        edit(task) { complete() }
        server.fail(401)

        val (result, _) = sync()
        val (again, requests) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.CredentialsRejected), result)
        assertEquals(SyncResult.Failed(SyncProblem.CredentialsRejected), again)
        assertTrue(requests.isEmpty())
        assertTrue(credentialsState.rejected)
        assertEquals(TaskState.CHANGED, store.task("Milch")?.state)
    }
}

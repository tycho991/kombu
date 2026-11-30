package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskListState
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.sync.SyncResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 3.1 of task-sync: server changes of the chosen lists are downloaded (design D5). */
class TaskPullTest : TaskSyncTestBase() {
    @Test
    fun anItemAddedByAnotherMemberArrives() = runTest {
        val (path, list) = shared()
        val etag = server.putObject(path, "eier.ics", ics("eier", "Eier"))

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        val eier = checkNotNull(store.task("Eier"))
        assertEquals(TaskState.SYNCED, eier.state)
        assertEquals(etag, eier.baseEtag)
        assertEquals(list.localId, eier.listId)
        assertEquals(href(path, "eier"), eier.href)
        assertTrue(requests.none { it.startsWith("PUT") })
        assertEquals(7_000L, store.lastSuccessAt)
    }

    @Test
    fun anUnchangedListIsNotDownloadedAgain() = runTest {
        val (path, _) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        sync()

        val (_, requests) = sync()

        assertTrue(requests.none { it.startsWith(REPORT) })
    }

    @Test
    fun notChosenListsAreNeverDownloaded() = runTest {
        shared()
        val private = server.addCollection("To-do")
        server.putObject(private, "steuer.ics", ics("steuer", "Steuer"))

        val (_, requests) = sync()

        assertTrue(requests.none { it.contains(private) })
        assertNull(store.task("Steuer"))
    }

    @Test
    fun noChosenListMeansNoRequest() = runTest {
        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun changesOnTheServerReplaceTheSyncedVersionAndTheListDetails() = runTest {
        val (path, list) = shared()
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        sync()
        val etag = server.putObject(path, "milch.ics", ics("milch", "Hafermilch"))
        server.stored.getValue(path).writable = false

        sync()

        val milch = checkNotNull(store.task("Hafermilch"))
        assertEquals(TaskState.SYNCED to etag, milch.state to milch.baseEtag)
        assertEquals(false, store.list(list.localId)?.writable)
        assertTrue(store.list(list.localId)?.ctag != null)
    }

    @Test
    fun completedTasksAreKeptForReadingOffline() = runTest {
        val (path, _) = shared()
        val done = checkNotNull(VTodo.parse(ics("brot", "Brot"), clock)).apply { complete() }.toIcs()
        server.putObject(path, "brot.ics", done)
        server.putObject(path, "milch.ics", ics("milch", "Milch"))

        sync()

        assertEquals(2, store.all.size)
        assertEquals(TaskStatus.COMPLETED, store.task("Brot")?.base?.let { VTodo.parse(it)?.status })
    }

    @Test
    fun aTaskDeletedElsewhereAndUnchangedHereIsRemoved() = runTest {
        val (path, _) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        server.putObject(path, "salz.ics", ics("salz", "Salz"))
        sync()
        store.task("Salz")?.let { store.edit(it, it.copy(state = TaskState.DELETED, localChangeAt = 1)) }
        server.removeObject(path, "eier.ics")
        server.removeObject(path, "salz.ics")

        val (_, requests) = sync()

        assertNull(store.task("Eier"))
        assertNull(store.task("Salz"))
        assertTrue(requests.none { it.startsWith("DELETE") })
    }

    @Test
    fun aTaskDeletedElsewhereAndChangedHereBecomesAConflict() = runTest {
        val (path, _) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        sync()
        edit(checkNotNull(store.task("Eier"))) { summary = "Bio-Eier" }
        server.removeObject(path, "eier.ics")

        val (_, requests) = sync()

        val eier = checkNotNull(store.task("Bio-Eier"))
        assertEquals(TaskState.CONFLICT to TaskConflict.DELETED_ON_SERVER, eier.state to eier.conflict)
        assertTrue(requests.none { it.startsWith("PUT") })
        assertNull(onServer(path, "eier"))
    }

    @Test
    fun aConflictKeepsTheServerVersionUpToDate() = runTest {
        val (path, list) = shared()
        val first = server.putObject(path, "k.ics", ics("k", "Milch"))
        val conflict = store.add(
            LocalTask(
                listId = list.localId,
                href = href(path, "k"),
                base = ics("k", "Milch"),
                baseEtag = "\"old\"",
                local = ics("k", "Vollmilch"),
                state = TaskState.CONFLICT,
                conflict = TaskConflict.BOTH_CHANGED,
                server = ics("k", "Milch"),
                serverEtag = first,
            ),
        )
        val second = server.putObject(path, "k.ics", ics("k", "Sojamilch"))

        val (_, requests) = sync()

        val updated = checkNotNull(store.byHref(conflict.href))
        assertEquals(second, updated.serverEtag)
        assertEquals("Sojamilch", updated.server?.let { VTodo.parse(it)?.summary })
        assertEquals("Vollmilch", summaryOf(updated))
        assertTrue(requests.none { it.startsWith("PUT") })

        server.removeObject(path, "k.ics")
        sync()
        assertNull(store.byHref(conflict.href)?.server)
        assertEquals(TaskState.CONFLICT, store.byHref(conflict.href)?.state)
    }

    @Test
    fun aListUnsharedWithPendingChangesKeepsThemAndComesBack() = runTest {
        val (path, list) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        server.putObject(path, "milch.ics", ics("milch", "Milch"))
        sync()
        edit(checkNotNull(store.task("Milch"))) { complete() }
        val saved = server.stored.getValue(path)
        server.removeCollection(path)

        val (result, requests) = sync()

        assertEquals(SyncResult.Success, result)
        assertEquals(TaskListState.GONE, store.list(list.localId)?.state)
        assertNull(store.task("Eier"))
        assertEquals(TaskState.CHANGED, store.task("Milch")?.state)
        assertTrue(requests.none { it.startsWith("PUT") })

        val back = server.addCollection("Einkauf", path = path)
        saved.objects.forEach { (file, obj) -> server.putObject(back, file, obj.ics) }
        sync()
        assertEquals(TaskListState.ACTIVE, store.list(list.localId)?.state)
        assertEquals(TaskStatus.COMPLETED, onServer(path, "milch")?.status)
    }

    @Test
    fun anInterruptedPullKeepsTheOldChangeTagAndIsRedone() = runTest {
        val (path, list) = shared()
        server.putObject(path, "eier.ics", ics("eier", "Eier"))
        server.fail(500) { it.method == REPORT && it.body?.utf8().orEmpty().contains("calendar-multiget") }

        val (failed, _) = sync()

        assertEquals(SyncResult.Failed(SyncProblem.ServerError(500)), failed)
        assertNull(store.list(list.localId)?.ctag)
        assertEquals(SyncProblem.ServerError(500), store.problem)
        server.heal()
        sync()
        assertTrue(store.task("Eier") != null)
    }

    @Test
    fun objectsThatAreNoTaskAreKeptAndNeverWritten() = runTest {
        val (path, _) = shared()
        val event = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:e\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        server.putObject(path, "e.ics", event)

        sync()
        val (_, requests) = sync()

        // XML parsing turns CRLF into LF; the text is otherwise kept as it is.
        val stored = store.byHref(href(path, "e"))?.base
        assertEquals(event.replace("\r\n", "\n").trim(), stored?.replace("\r\n", "\n")?.trim())
        assertTrue(requests.none { it.startsWith("PUT") || it.startsWith("DELETE") })
    }

    @Test
    fun nobodySignedInSyncsNothing() = runTest {
        shared()
        signedIn = false

        val (result, requests) = sync()

        assertEquals(SyncResult.NotSignedIn, result)
        assertTrue(requests.isEmpty())
        assertNull(store.lastSuccessAt)
    }
}

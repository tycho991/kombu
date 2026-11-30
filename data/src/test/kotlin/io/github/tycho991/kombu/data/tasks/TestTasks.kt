package io.github.tycho991.kombu.data.tasks

import io.github.tycho991.kombu.caldavclient.VTodo
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** The fixed clock of the task tests. */
internal val taskClock: Clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC)

internal const val LIST_HREF = "https://cloud.example.org/remote.php/dav/calendars/alex/einkauf/"

internal fun taskList(name: String = "einkauf"): LocalTaskList = LocalTaskList(
    href = "https://cloud.example.org/remote.php/dav/calendars/alex/$name/",
    name = name.replaceFirstChar { it.uppercase() },
    color = 0xFF0082C9.toInt(),
    writable = true,
    ctag = null,
)

/** An invented task with a category, as Kombu writes it. */
internal fun ics(uid: String, summary: String): String =
    VTodo.new(uid, summary, taskClock).apply { categories = listOf("Kühlregal") }.toIcs()

internal fun completed(ics: String): String = checkNotNull(VTodo.parse(ics, taskClock)).apply { complete() }.toIcs()

internal fun synced(listId: Long, uid: String, summary: String): LocalTask = LocalTask(
    listId = listId,
    href = "$LIST_HREF$uid.ics",
    base = ics(uid, summary),
    baseEtag = "\"$uid-1\"",
    state = TaskState.SYNCED,
)

internal fun everyState(listId: Long): List<LocalTask> = listOf(
    synced(listId, "s", "Brot"),
    LocalTask(
        listId = listId,
        href = "${LIST_HREF}c.ics",
        local = ics("c", "Eier"),
        state = TaskState.CREATED,
        localChangeAt = 3,
    ),
    synced(listId, "h", "Milch").let {
        it.copy(local = completed(checkNotNull(it.base)), state = TaskState.CHANGED, localChangeAt = 4)
    },
    synced(listId, "d", "Salz").copy(state = TaskState.DELETED, localChangeAt = 5),
    synced(listId, "k", "Käse").let {
        it.copy(
            local = ics("k", "Bergkäse"),
            state = TaskState.CONFLICT,
            conflict = TaskConflict.BOTH_CHANGED,
            server = ics("k", "Gouda"),
            serverEtag = "\"k-2\"",
        )
    },
    synced(listId, "r", "Reis").copy(
        local = ics("r", "Basmati"),
        state = TaskState.CHANGED,
        uploadError = TaskUploadError.READ_ONLY,
        localChangeAt = 6,
    ),
)

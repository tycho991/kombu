package io.github.tycho991.kombu.caldavclient

import okhttp3.HttpUrl

/** A collection on the CalDAV server that accepts tasks (VTODO), owned by the account or shared with it. */
public data class TaskList(
    /** The address of the collection, ending with a slash. */
    val href: HttpUrl,
    /** The name shown to users, or `null` when the server has none. */
    val name: String?,
    /** The color as ARGB, or `null` when the server has none. */
    val color: Int?,
    /** The change tag (`getctag`): it changes whenever a task of the list changes. */
    val ctag: String?,
    /** The token for a later incremental sync, or `null` when the server offers none. */
    val syncToken: String?,
    /** Whether the account may create, change and delete tasks in the list. */
    val writable: Boolean,
)

/** The address and version of one task, as listed without its content. */
public data class TaskEntry(
    /** The address of the task. */
    val href: HttpUrl,
    /** The ETag of the version on the server, as sent in HTTP headers (quoted). */
    val etag: String,
)

/** One task with its content. */
public data class TaskResource(
    /** The address of the task. */
    val href: HttpUrl,
    /** The ETag of the version on the server, as sent in HTTP headers (quoted). */
    val etag: String,
    /** The iCalendar object; [VTodo.parse] reads it. */
    val ics: String,
)

/** What Kombu expects at an address before it writes a task there. */
public sealed interface Expected {
    /** No task exists yet at the address (`If-None-Match: *`). */
    public data object New : Expected

    /** The server still holds the version with [etag] (`If-Match`). */
    public data class Version(
        /** The ETag Kombu read, as sent in HTTP headers (quoted). */
        val etag: String,
    ) : Expected
}

/** The outcome of writing or deleting a task when the server answered. */
public sealed interface WriteResult {
    /** The server took the change; [etag] is the new version, or `null` when the server did not say. */
    public data class Written(
        /** The ETag of the new version as sent in HTTP headers, or `null`; the next listing supplies it then. */
        val etag: String?,
    ) : WriteResult

    /** The server holds another version than expected, or a task already exists; nothing was changed. */
    public data object Conflict : WriteResult

    /** The task no longer exists on the server. */
    public data object Gone : WriteResult

    /** The account may read the list but not write to it, for example a list shared read-only; nothing changed. */
    public data object ReadOnly : WriteResult
}

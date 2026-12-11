package io.github.tycho991.kombu.caldavclient

import okhttp3.HttpUrl

/** A collection on the CalDAV server that accepts tasks (VTODO), owned by the account or shared with it. */
public data class TaskList(
    /** The address of the collection, ending with a slash. */
    val href: HttpUrl,
    /**
     * The name shown to users, or `null` when the server has none. For a list another account owns, the owner's name
     * that Nextcloud appends in parentheses is removed (design D2 of shared-list-names).
     */
    val name: String?,
    /** The color as ARGB, or `null` when the server has none. */
    val color: Int?,
    /** The change tag (`getctag`): it changes whenever a task of the list changes. */
    val ctag: String?,
    /** The token for a later incremental sync, or `null` when the server offers none. */
    val syncToken: String?,
    /** Whether the account may create, change and delete tasks in the list. */
    val writable: Boolean,
    /** Whether the account owns the list; a list without an owner on the server counts as owned (design D3). */
    val owned: Boolean = true,
    /** The display name of the owner when another account owns the list and the server reports it, else `null`. */
    val ownerName: String? = null,
    /** Whether the account owns the list and has shared it with at least one other account or group. */
    val sharedByMe: Boolean = false,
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

/** A collection on the CalDAV server that accepts events (VEVENT), owned by the account or shared with it. */
public data class EventCalendar(
    /** The address of the collection, ending with a slash. */
    val href: HttpUrl,
    /**
     * The name shown to users, or `null` when the server has none. For a calendar another account owns, the owner's
     * name that Nextcloud appends in parentheses is removed (design D2 of shared-list-names).
     */
    val name: String?,
    /** The color as ARGB, or `null` when the server has none. */
    val color: Int?,
    /** The description (`calendar-description`), or `null` when the calendar has none. */
    val description: String?,
    /** The change tag (`getctag`): it changes whenever an event of the calendar changes. */
    val ctag: String?,
    /** Whether the account may create, change and delete events in the calendar. */
    val writable: Boolean,
    /** Whether the account owns the calendar; `false` for a calendar shared by another account or of unknown owner. */
    val owned: Boolean,
    /** The display name of the owner when another account owns the calendar and the server reports it, else `null`. */
    val ownerName: String? = null,
    /** Whether the account owns the calendar and has shared it with at least one other account or group. */
    val sharedByMe: Boolean = false,
)

/** The address and version of one event, as listed without its content. */
public data class EventEntry(
    /** The address of the event. */
    val href: HttpUrl,
    /** The ETag of the version on the server, as sent in HTTP headers (quoted). */
    val etag: String,
)

/** One event with its content. */
public data class EventResource(
    /** The address of the event. */
    val href: HttpUrl,
    /** The ETag of the version on the server, as sent in HTTP headers (quoted). */
    val etag: String,
    /** The iCalendar object; [VEvent.parse] reads it. */
    val ics: String,
)

/** The outcome of changing a calendar's description when the server answered. */
public sealed interface DescriptionResult {
    /** The server took the new description. */
    public data object Written : DescriptionResult

    /** The account does not own the calendar, so nothing was sent: only the owner may change it for everyone. */
    public data object NotOwner : DescriptionResult
}

/** A user or group of the server that a task list or calendar can be shared with (spec caldav-sharing). */
public data class Sharee(
    /**
     * The principal relative to the DAV root, as Nextcloud names it in shares, such as `principals/users/kim` or
     * `principals/groups/familie`; it is the address needed to share with them.
     */
    val principal: String,
    /** The display name, or `null` when the server reports none. */
    val name: String?,
    /** Whether it is a group rather than a single user. */
    val group: Boolean,
)

/** One share of a task list or calendar the account owns. */
public data class Share(
    /** The user or group it is shared with. */
    val sharee: Sharee,
    /** Whether they may write; `false` for a read-only share. */
    val writable: Boolean,
)

/** The outcome of sharing a task list or calendar when the server answered or nothing was sent. */
public sealed interface ShareResult {
    /** The server took the share. */
    public data object Shared : ShareResult

    /** The account does not own the collection, so nothing was sent: only the owner may share it. */
    public data object NotOwner : ShareResult
}

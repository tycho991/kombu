# Module caldav-client

Access to the task lists of a Nextcloud over CalDAV (OpenSpec change `caldav-client`, capability `caldav-tasks`): finding and creating task lists, listing, fetching, writing and deleting tasks, with every write guarded by the ETag Kombu read, so that a change made elsewhere is reported as a conflict and never overwritten. `VTodo` reads and writes one task with ical4j and keeps every property Kombu does not use. `VTodo.merge` combines a local and a server version of a task property by property, for the task sync (OpenSpec change `task-sync`).

The client uses dav4jvm on Ktor with Kombu's `OkHttpClient` as engine, and the credentials and result types of `nextcloud-auth`.

This module is pure Kotlin/JVM and has no Android dependency.

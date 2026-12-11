package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.data.tasks.TaskListsApi
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The account's task lists on a pretend server, which tests change and take offline. */
class FakeTaskListsApi : TaskListsApi {
    val remote = mutableListOf<TaskList>()
    var online = true
    val created = mutableListOf<String>()

    /** A task list at `calendars/alex/<path>/`, as Nextcloud names own and shared lists. */
    fun add(
        path: String,
        name: String,
        writable: Boolean = true,
        color: Int? = null,
        owned: Boolean = true,
        ownerName: String? = null,
        sharedByMe: Boolean = false,
    ): TaskList = TaskList(
        "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
        name,
        color,
        "ctag",
        null,
        writable,
        owned,
        ownerName,
        sharedByMe,
    ).also { remote += it }

    override suspend fun taskLists(): NextcloudResult<List<TaskList>> =
        if (online) NextcloudResult.Success(remote.toList()) else NextcloudResult.Failure(NextcloudError.Unreachable)

    override suspend fun createTaskList(name: String): NextcloudResult<TaskList> = if (online) {
        created += name
        NextcloudResult.Success(add(name.lowercase(), name))
    } else {
        NextcloudResult.Failure(NextcloudError.Unreachable)
    }
}

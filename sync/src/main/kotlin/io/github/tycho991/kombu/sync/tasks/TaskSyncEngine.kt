package io.github.tycho991.kombu.sync.tasks

import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.TaskList
import io.github.tycho991.kombu.caldavclient.TaskResource
import io.github.tycho991.kombu.data.account.DisplayNameSource
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.LocalTaskStore
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.sync.SyncAbort
import io.github.tycho991.kombu.sync.SyncJob
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.orAbort
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Syncs the chosen task lists with the CalDAV server (spec task-sync, design D5 of task-sync): it pulls server
 * changes of every list whose change tag moved, then pushes local changes, guarded by ETags and merged per
 * property where the server moved meanwhile. If a local change was made while it ran, it pushes once more.
 * Callers serialise runs; the [io.github.tycho991.kombu.sync.SyncRunner] holds the lock.
 *
 * After the pull, it brings the chore list in line (design D6 and D9 of household-chores).
 *
 * @param credentials the signed-in account, or `null` when nobody is signed in.
 * @param displayName the display name of the account, fetched by the chore sync when it is missing.
 * @param zone the time zone that turns completion times into days.
 * @param clock the current time in epoch milliseconds.
 */
class TaskSyncEngine(
    private val client: CalDavClient,
    private val store: LocalTaskStore,
    private val credentialsState: CredentialsState,
    private val credentials: suspend () -> NextcloudCredentials?,
    private val displayName: DisplayNameSource? = null,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val clock: () -> Long = System::currentTimeMillis,
) : SyncJob {
    /** Runs one task sync and records its outcome in the store. */
    override suspend fun run(): SyncResult {
        val account = credentials()
        val result = when {
            account == null -> SyncResult.NotSignedIn

            credentialsState.credentialsRejected() -> SyncResult.Failed(SyncProblem.CredentialsRejected)

            else -> try {
                sync(TaskSession(client, store, account))
                SyncResult.Success
            } catch (abort: SyncAbort) {
                SyncResult.Failed(abort.problem)
            }
        }
        when {
            account == null -> Unit

            result is SyncResult.Failed -> {
                store.recordProblem(result.problem)
                if (result.problem == SyncProblem.CredentialsRejected) credentialsState.rejectCredentials()
            }

            else -> store.recordSuccess(clock())
        }
        return result
    }

    private suspend fun sync(session: TaskSession) {
        if (store.lists().isEmpty()) return
        val localChangeSeq = store.localChangeSeq()
        TaskPullStep(session).run()
        ChoreReconcile(store, MillisClock(clock), zone, displayName).run()
        val push = TaskPushStep(session)
        push.run()
        if (store.localChangeSeq() != localChangeSeq) push.run()
    }
}

/** What one task run works with. */
internal class TaskSession(
    val client: CalDavClient,
    val store: LocalTaskStore,
    val credentials: NextcloudCredentials,
) {
    /** The server version of the task at [href] in [list], or `null` if it no longer exists. */
    suspend fun fetchOne(list: LocalTaskList, href: String): TaskResource? =
        client.fetchTasks(credentials, list.remote(), listOf(href.toHttpUrl())).orAbort().firstOrNull()
}

/** The list as `caldav-client` addresses it. */
internal fun LocalTaskList.remote(): TaskList = TaskList(href.toHttpUrl(), name, color, ctag, null, writable)

internal fun HttpUrl.key(): String = toString()

/** A clock that reads the engine's time source, for the parts that work with java.time. */
private class MillisClock(private val source: () -> Long, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MillisClock(source, zone)

    override fun instant(): Instant = Instant.ofEpochMilli(source())
}

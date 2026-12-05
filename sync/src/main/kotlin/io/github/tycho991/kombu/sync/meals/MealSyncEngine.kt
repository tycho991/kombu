package io.github.tycho991.kombu.sync.meals

import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.caldavclient.EventResource
import io.github.tycho991.kombu.data.meals.LocalMealStore
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.RecipeIds
import io.github.tycho991.kombu.data.meals.SyncedPeriod
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.tasks.CredentialsState
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.sync.SyncAbort
import io.github.tycho991.kombu.sync.SyncJob
import io.github.tycho991.kombu.sync.SyncResult
import io.github.tycho991.kombu.sync.orAbort
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Syncs the plan calendar with the CalDAV server (spec meal-sync, design D6 of meal-plan): it pulls the server's
 * events of the synced period when the calendar's change tag or the period moved, then pushes local changes, guarded
 * by ETags and merged per unit where the server moved meanwhile. If a local change was made while it ran, it pushes
 * once more. Without a plan calendar there is nothing to do. Callers serialise runs; the
 * [io.github.tycho991.kombu.sync.SyncRunner] holds the lock.
 *
 * @param credentials the signed-in account, or `null` when nobody is signed in.
 * @param recipeIds the Cookbook ids of recipes that meals wait for.
 * @param clock the current time; its zone decides where the current week starts.
 */
class MealSyncEngine(
    private val client: CalDavClient,
    private val store: LocalMealStore,
    private val credentialsState: CredentialsState,
    private val credentials: suspend () -> NextcloudCredentials?,
    private val recipeIds: RecipeIds,
    private val clock: Clock = DeviceClock,
) : SyncJob {
    /** Runs one meal sync and records its outcome in the store. */
    override suspend fun run(): SyncResult {
        val account = credentials()
        val result = when {
            account == null -> SyncResult.NotSignedIn

            credentialsState.credentialsRejected() -> SyncResult.Failed(SyncProblem.CredentialsRejected)

            else -> try {
                sync(MealSession(client, store, account, recipeIds))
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

            else -> store.recordSuccess(clock.millis())
        }
        return result
    }

    private suspend fun sync(session: MealSession) {
        if (store.calendar() == null) return
        val localChangeSeq = store.localChangeSeq()
        MealPullStep(session, period()).run()
        val push = MealPushStep(session)
        push.run()
        if (store.localChangeSeq() != localChangeSeq) push.run()
    }

    /** The [SyncedPeriod] around today, from midnight to midnight in the clock's zone (design D6). */
    private fun period(): Period {
        val today = LocalDate.now(clock)
        return Period(
            from = SyncedPeriod.firstDay(today).atStartOfDay(clock.zone).toInstant(),
            to = SyncedPeriod.endDay(today).atStartOfDay(clock.zone).toInstant(),
        )
    }
}

/** The synced period of one run (spec meal-sync, "Synced period"). */
internal data class Period(val from: Instant, val to: Instant)

/** What one meal run works with. */
internal class MealSession(
    val client: CalDavClient,
    val store: LocalMealStore,
    val credentials: NextcloudCredentials,
    val recipeIds: RecipeIds,
) {
    /** The server versions of the events at [hrefs] in [calendar]; events that no longer exist are left out. */
    suspend fun fetch(calendar: PlanCalendar, hrefs: Collection<String>): List<EventResource> = if (hrefs.isEmpty()) {
        emptyList()
    } else {
        client.fetchEvents(credentials, calendar.remote(), hrefs.map { it.toHttpUrl() }).orAbort()
    }

    /** The server version of the event at [href] in [calendar], or `null` if it no longer exists. */
    suspend fun fetchOne(calendar: PlanCalendar, href: String): EventResource? =
        fetch(calendar, listOf(href)).firstOrNull()
}

/** The calendar as `caldav-client` addresses it. */
internal fun PlanCalendar.remote(): EventCalendar =
    EventCalendar(href.toHttpUrl(), name, color, description, ctag, writable, owned)

/** The system clock in the time zone the device has at the moment of each call, which may change while Kombu runs. */
private object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()
}

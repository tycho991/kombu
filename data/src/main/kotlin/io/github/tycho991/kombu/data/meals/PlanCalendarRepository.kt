package io.github.tycho991.kombu.data.meals

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.CalDavClient
import io.github.tycho991.kombu.caldavclient.DescriptionResult
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.data.meals.db.problemOrNull
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.meals.db.toModel
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.StopResult
import io.github.tycho991.kombu.nextcloudauth.NextcloudCredentials
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The account's calendars on the server, as choosing the plan calendar needs them. */
interface PlanCalendarsApi {
    /** Every calendar for events of the account. */
    suspend fun calendars(): NextcloudResult<List<EventCalendar>>

    /** Creates a calendar named [name] with [color] as `#RRGGBB`, or none. */
    suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar>

    /** Replaces the description of [calendar] with [text], if the account owns it. */
    suspend fun setDescription(calendar: EventCalendar, text: String): NextcloudResult<DescriptionResult>
}

/** [PlanCalendarsApi] through [CalDavClient] for the signed-in account; without one, calls fail as unauthorized. */
class CalDavPlanCalendarsApi(
    private val client: CalDavClient,
    private val credentials: suspend () -> NextcloudCredentials?,
) : PlanCalendarsApi {
    override suspend fun calendars(): NextcloudResult<List<EventCalendar>> =
        credentials()?.let { client.calendars(it) } ?: unauthorized

    override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> =
        credentials()?.let { client.createCalendar(it, name, color) } ?: unauthorized

    override suspend fun setDescription(calendar: EventCalendar, text: String): NextcloudResult<DescriptionResult> =
        credentials()?.let { client.setCalendarDescription(it, calendar, text) } ?: unauthorized

    private companion object {
        val unauthorized = NextcloudResult.Failure(NextcloudError.Unauthorized)
    }
}

/** A calendar of the account and whether it is the plan calendar on this device. */
data class AvailableCalendar(val calendar: EventCalendar, val chosen: Boolean)

/** The outcome of choosing or creating the plan calendar. */
sealed interface ChooseResult {
    /** [calendar] is the plan calendar now. */
    data class Chosen(val calendar: PlanCalendar) : ChooseResult

    /**
     * The current plan calendar has [count] pending changes or conflicts; nothing changed on the device. [created] is
     * a calendar just created on the server that waits to be chosen once the user confirms.
     */
    data class NeedsConfirmation(val count: Int, val created: EventCalendar? = null) : ChooseResult
}

/** The outcome of changing the slot times. */
sealed interface SlotTimesResult {
    /** The times are in the calendar's description and on the device. */
    data object Saved : SlotTimesResult

    /** No plan calendar is chosen. */
    data object NoCalendar : SlotTimesResult

    /** The account does not own the plan calendar, so only its owner may change the times. */
    data object NotOwner : SlotTimesResult

    /** The server could not take the times, see [error]; nothing changed. */
    data class Failed(val error: NextcloudError) : SlotTimesResult
}

/** The state of the meal sync and the plan calendar, for the status light. */
data class MealSyncStatus(
    val lastSuccessAt: Long?,
    val problem: SyncProblem?,
    val calendar: PlanCalendar?,
    val pending: Int,
    val conflicts: Int,
    val refused: Int,
)

/**
 * Which calendar Kombu uses as the plan on this device, and its shared slot times (design D3 and D8 of meal-plan).
 * There is at most one plan calendar; other calendars of the account are never downloaded.
 */
class PlanCalendarRepository(private val database: KombuDatabase, private val api: PlanCalendarsApi) {
    private val calendars = database.planCalendarDao()
    private val meals = database.mealDao()
    private val views = database.mealViewDao()
    private val status = database.mealSyncStatusDao()

    /** The plan calendar, or `null` when none is chosen. */
    fun calendar(): Flow<PlanCalendar?> = calendars.observe().map { it?.toModel() }

    /** The account's calendars from the server, each marked whether it is the plan calendar; needs the network. */
    suspend fun availableCalendars(): NextcloudResult<List<AvailableCalendar>> = when (val result = api.calendars()) {
        is NextcloudResult.Failure -> result

        is NextcloudResult.Success -> {
            val chosen = calendars.get()?.href
            NextcloudResult.Success(result.value.map { AvailableCalendar(it, it.href.toString() == chosen) })
        }
    }

    /** The pending changes and conflicts of the current plan calendar that changing it would lose. */
    suspend fun unsyncedCount(): Int = views.countUnsynced()

    /**
     * Uses [calendar] as the plan from now on; the next sync downloads its meals. The meals of a previous plan
     * calendar are removed from the device, but only when [confirmed] if any of them is pending or in conflict.
     */
    suspend fun choose(calendar: EventCalendar, confirmed: Boolean = false): ChooseResult = database.withTransaction {
        val href = calendar.href.toString()
        val current = calendars.get()?.toModel()
        val unsynced = views.countUnsynced()
        when {
            current?.href == href -> ChooseResult.Chosen(current)

            current != null && unsynced > 0 && !confirmed -> ChooseResult.NeedsConfirmation(unsynced)

            else -> {
                meals.deleteAll()
                calendars.deleteAll()
                val chosen = PlanCalendar(
                    href = href,
                    name = calendar.name,
                    color = calendar.color,
                    description = calendar.description,
                    writable = calendar.writable,
                    owned = calendar.owned,
                    slots = SlotTimesLine.read(calendar.description),
                    ownerName = calendar.ownerName,
                    sharedByMe = calendar.sharedByMe,
                )
                ChooseResult.Chosen(chosen.copy(localId = calendars.insert(chosen.toEntity())))
            }
        }
    }

    /**
     * Creates a calendar named [name] with [color] in Nextcloud, writes the default slot times into its description
     * with [label], and uses it as the plan. Nothing is created without network, nor while the current plan calendar
     * has pending changes and the user has not [confirmed] to drop them.
     */
    suspend fun create(
        name: String,
        color: String?,
        label: String,
        confirmed: Boolean = false,
    ): NextcloudResult<ChooseResult> {
        val unsynced = views.countUnsynced()
        return if (calendars.get() != null && unsynced > 0 && !confirmed) {
            NextcloudResult.Success(ChooseResult.NeedsConfirmation(unsynced))
        } else {
            when (val result = api.createCalendar(name, color)) {
                is NextcloudResult.Failure -> result

                is NextcloudResult.Success -> {
                    // Changes may have become pending during the network call: choosing checks again.
                    val created = described(result.value, label)
                    when (val choice = choose(created, confirmed)) {
                        is ChooseResult.NeedsConfirmation -> NextcloudResult.Success(choice.copy(created = created))
                        is ChooseResult.Chosen -> NextcloudResult.Success(choice)
                    }
                }
            }
        }
    }

    /** [created] with the default slot times written into its description, or as it is if that write fails. */
    private suspend fun described(created: EventCalendar, label: String): EventCalendar {
        val text = SlotTimesLine.write(created.description, SlotTimes.DEFAULT, label)
        val written = api.setDescription(created, text) == NextcloudResult.Success(DescriptionResult.Written)
        return if (written) created.copy(description = text) else created
    }

    /**
     * Stops using the plan calendar and removes its meals from the device; the calendar on the server stays as it is.
     * With pending changes or conflicts, it happens only when [confirmed]; otherwise their number is returned.
     */
    suspend fun stopUsing(confirmed: Boolean = false): StopResult = database.withTransaction {
        val unsynced = views.countUnsynced()
        if (unsynced > 0 && !confirmed) {
            StopResult.NeedsConfirmation(unsynced)
        } else {
            meals.deleteAll()
            calendars.deleteAll()
            StopResult.Stopped
        }
    }

    /**
     * Writes [times] into the plan calendar's description with [label], keeping its other text, and uses them on the
     * device (spec meal-plan, "Changing the slot times"). Needs the network and that the account owns the calendar.
     */
    suspend fun setSlotTimes(times: SlotTimes, label: String): SlotTimesResult {
        val calendar = calendars.get()?.toModel()
        return when {
            calendar == null -> SlotTimesResult.NoCalendar

            !calendar.owned -> SlotTimesResult.NotOwner

            else -> when (val current = api.descriptionOf(calendar)) {
                is NextcloudResult.Failure -> SlotTimesResult.Failed(current.error)
                is NextcloudResult.Success -> write(calendar, SlotTimesLine.write(current.value, times, label))
            }
        }
    }

    /** Writes [text] as the description of [calendar] and, once the server took it, stores it with its times. */
    private suspend fun write(calendar: PlanCalendar, text: String): SlotTimesResult =
        when (val result = api.setDescription(calendar.toEventCalendar(), text)) {
            is NextcloudResult.Failure -> SlotTimesResult.Failed(result.error)

            NextcloudResult.Success(DescriptionResult.NotOwner) -> SlotTimesResult.NotOwner

            is NextcloudResult.Success -> {
                database.withTransaction {
                    val stored = calendars.byLocalId(calendar.localId)?.toModel()
                    if (stored != null) {
                        calendars.update(stored.copy(description = text, slots = SlotTimesLine.read(text)).toEntity())
                    }
                }
                SlotTimesResult.Saved
            }
        }

    /** The last successful meal sync, the current problem, the plan calendar and the counts of its meals. */
    fun status(): Flow<MealSyncStatus> = combine(status.observe(), calendars.observe(), views.counts()) { row, cal, n ->
        MealSyncStatus(row?.lastSuccessAt, row?.problemOrNull(), cal?.toModel(), n.pending, n.conflicts, n.refused)
    }

    /** Deletes the plan calendar, its meals and the meal sync state, for logout. */
    suspend fun clearAll() {
        database.withTransaction {
            meals.deleteAll()
            calendars.deleteAll()
            status.deleteAll()
        }
    }

    private companion object {
        fun PlanCalendar.toEventCalendar(): EventCalendar =
            EventCalendar(href.toHttpUrl(), name, color, description, ctag, writable, owned)
    }
}

/**
 * The description of [calendar] as the server has it now, so that text another member wrote since the last sync is
 * kept; the stored one if the server no longer lists the calendar, which the write then reports.
 */
private suspend fun PlanCalendarsApi.descriptionOf(calendar: PlanCalendar): NextcloudResult<String?> =
    when (val result = calendars()) {
        is NextcloudResult.Failure -> result

        is NextcloudResult.Success -> NextcloudResult.Success(
            result.value.firstOrNull { it.href.toString() == calendar.href }?.description ?: calendar.description,
        )
    }

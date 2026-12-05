package io.github.tycho991.kombu.data.meals

import androidx.room.withTransaction
import io.github.tycho991.kombu.caldavclient.EventTimes
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.db.MealEntity
import io.github.tycho991.kombu.data.meals.db.bumpLocalChangeSeq
import io.github.tycho991.kombu.data.meals.db.toEntity
import io.github.tycho991.kombu.data.meals.db.toModel
import io.github.tycho991.kombu.data.recipes.Resolution
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase
import io.github.tycho991.kombu.data.tasks.TaskConflict
import io.github.tycho991.kombu.data.tasks.TaskState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** A recipe a meal is planned for: the local recipe and its Cookbook id, which it lacks until it is uploaded. */
data class PlannedRecipe(val localId: Long, val remoteId: String?)

/** A change to one meal the user makes in Kombu (design D5 of meal-plan). */
sealed interface MealEdit {
    /** A new title. */
    data class Rename(val title: String) : MealEdit

    /** New servings, or `null` to remove them. */
    data class SetServings(val servings: Int?) : MealEdit

    /** Moves the meal to [slot] on [date]. */
    data class Move(val date: LocalDate, val slot: MealSlot) : MealEdit
}

/** The outcome of an edit of the plan. */
sealed interface MealResult {
    /** The edit is stored as a pending change of the meal [localId]. */
    data class Done(val localId: Long) : MealResult

    /** No plan calendar is chosen; nothing changed. */
    data object NoCalendar : MealResult

    /** The account may only read the plan calendar; nothing changed. */
    data object ReadOnly : MealResult

    /** The plan calendar is gone from the account; nothing changed. */
    data object CalendarGone : MealResult

    /** The meal is in conflict and waits for the user's decision; nothing changed. */
    data object InConflict : MealResult

    /** The meal repeats, and Kombu does not change repeating events; nothing changed. */
    data object Recurring : MealResult

    /** There is no such meal, or it is deleted or unreadable; nothing changed. */
    data object NotFound : MealResult
}

/**
 * The meals of the plan calendar on the device (design D4, D5 and D7 of meal-plan): the week view, offline edits
 * with at most one pending change per meal, and conflict resolution. Every edit is one transaction and raises the
 * change counter, so a running sync uploads it in the same run. Servings are written to an event's description in
 * the app's language through [servingsWording], such as `4 servings`; [server] is the signed-in server, for recipe
 * links.
 */
// Each public function is one use of the plan by the screens; splitting the repository would scatter the edits and
// the placement of meals that must agree.
@Suppress("TooManyFunctions")
class MealRepository(
    private val database: KombuDatabase,
    private val servingsWording: (Int) -> String,
    private val server: suspend () -> HttpUrl?,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val newUid: () -> String = { UUID.randomUUID().toString() },
) {
    private val calendars = database.planCalendarDao()
    private val meals = database.mealDao()
    private val views = database.mealViewDao()
    private val status = database.mealSyncStatusDao()

    /**
     * The meals of the seven days from [firstDay], each on its day and in the slot nearest to its start, recurring
     * events once per occurrence (spec meal-plan, "Week view" and "Slot of an event").
     */
    fun week(firstDay: LocalDate): Flow<List<PlannedMeal>> = between(firstDay, firstDay.plusDays(DAYS_PER_WEEK))

    /** The meals from [first] up to, not including, [end], as [week] gives them. */
    fun between(first: LocalDate, end: LocalDate): Flow<List<PlannedMeal>> {
        val zone = zone()
        val (from, to) = period(first, end, zone)
        return combine(calendars.observe(), views.between(from.padded(-1), to.padded(1))) { calendar, rows ->
            place(rows, calendar?.toModel()?.slots ?: SlotTimes.DEFAULT, from, to, zone, server())
        }
    }

    /**
     * The starts of the meals planned for each local recipe, in epoch milliseconds, for the recipe suggestions (spec
     * "Recipe suggestions", design D6 of thumb-reach-layout). A recurring meal counts once.
     */
    fun recipeTimes(): Flow<Map<Long, List<Long>>> = views.recipeTimes().map { rows ->
        rows.groupBy({ it.recipeLocalId }, { it.at })
    }

    /** The meals from [first] up to and including [last], once, for adding them to a shopping list. */
    suspend fun mealsFrom(first: LocalDate, last: LocalDate): List<PlannedMeal> {
        val zone = zone()
        val (from, to) = period(first, last.plusDays(1), zone)
        val slots = calendars.get()?.toModel()?.slots ?: SlotTimes.DEFAULT
        return place(views.betweenOnce(from.padded(-1), to.padded(1)), slots, from, to, zone, server())
    }

    /** The meal [localId] as stored, for a conflict view; `null` when there is none. */
    suspend fun meal(localId: Long): LocalMeal? = meals.byLocalId(localId)?.toModel()

    /** The meal [localId] at its stored time, as the details show it; `null` when there is none or it is deleted. */
    fun planned(localId: Long): Flow<PlannedMeal?> = combine(meals.observe(localId), calendars.observe()) { row, cal ->
        row?.takeIf { it.state != TaskState.DELETED && it.readable && it.startAt != null }
            ?.let { first(it, cal?.toModel()?.slots ?: SlotTimes.DEFAULT, zone(), server()) }
    }

    /**
     * The local recipe a meal is for: the one it waits for, or the recipe on the device with the meal's Cookbook id.
     * `null` when the meal has none or the recipe is not on the device (spec "Opening a meal's recipe").
     */
    suspend fun recipeOf(meal: PlannedMeal): Long? = meal.pendingRecipeLocalId?.let { views.recipeWithLocalId(it) }
        ?: meal.recipeId?.takeIf { meal.pendingRecipeLocalId == null }?.let { views.recipeWithRemoteId(it) }

    /**
     * Plans [title] in [slot] on [date], as a recipe meal for [recipe] or a meal without recipe, with [servings] or
     * none, to be uploaded on the next sync.
     */
    suspend fun add(
        date: LocalDate,
        slot: MealSlot,
        title: String,
        recipe: PlannedRecipe? = null,
        servings: Int? = null,
    ): MealResult {
        val server = server()
        return database.withTransaction {
            val calendar = calendars.get()?.toModel() ?: return@withTransaction MealResult.NoCalendar
            refusal(calendar)?.let { return@withTransaction it }
            val uid = newUid()
            val start = date.atTime(calendar.slots.of(slot)).atZone(zone())
            val event = VEvent.create(uid, title, start, start.plusMinutes(SlotTimes.MEAL_MINUTES), clock)
            val remoteId = recipe?.remoteId?.takeIf { server != null }
            if (remoteId != null && server != null) event.setRecipe(remoteId, server)
            if (servings != null) event.setServings(servings, servingsWording(servings))
            val meal = LocalMeal(
                calendarId = calendar.localId,
                href = calendar.href.toHttpUrl().newBuilder().addPathSegment("$uid.ics").build().toString(),
                local = event.toIcs(),
                state = TaskState.CREATED,
                localChangeAt = clock.millis(),
                pendingRecipeLocalId = recipe?.localId?.takeIf { remoteId == null },
            )
            val localId = meals.insert(meal.toEntity(zone()))
            status.bumpLocalChangeSeq()
            MealResult.Done(localId)
        }
    }

    /**
     * Applies [edits] in order to the meal [localId] and stores them as one pending change, in one transaction, so a
     * sync uploads all of them or none. A refusal stores nothing; a call without edits writes nothing.
     */
    suspend fun change(localId: Long, vararg edits: MealEdit): MealResult = if (edits.isEmpty()) {
        MealResult.Done(localId)
    } else {
        database.withTransaction {
            val meal = meals.byLocalId(localId)?.toModel()
            val event = meal?.shown?.let { VEvent.parse(it, clock) }
            check(meal, event)?.let { return@withTransaction it }
            val calendar = checkNotNull(calendars.byLocalId(checkNotNull(meal).calendarId)).toModel()
            edits.forEach { checkNotNull(event).apply(it, calendar.slots) }
            val state = if (meal.state == TaskState.CREATED) TaskState.CREATED else TaskState.CHANGED
            save(
                meal.copy(
                    local = checkNotNull(event).toIcs(),
                    state = state,
                    uploadError = null,
                    localChangeAt = clock.millis(),
                ),
            )
            MealResult.Done(localId)
        }
    }

    /** Removes the meal [localId]: a meal never uploaded is gone at once, others are deleted on the next sync. */
    suspend fun remove(localId: Long): MealResult = database.withTransaction {
        val meal = meals.byLocalId(localId)?.toModel()
        val refused = check(meal, meal?.shown?.let { VEvent.parse(it, clock) })
        when {
            refused != null -> refused

            checkNotNull(meal).state == TaskState.CREATED -> {
                meals.delete(localId)
                status.bumpLocalChangeSeq()
                MealResult.Done(localId)
            }

            else -> {
                save(
                    meal.copy(
                        local = null,
                        state = TaskState.DELETED,
                        uploadError = null,
                        localChangeAt = clock.millis(),
                    ),
                )
                MealResult.Done(localId)
            }
        }
    }

    /**
     * Resolves the conflict of [seen], the meal as the user saw it, with [choice] (design D7 of meal-plan). Returns
     * `false` and changes nothing when the stored meal no longer equals [seen], for example after a sync brought a
     * newer server version; the app then shows the conflict again.
     */
    suspend fun resolve(seen: LocalMeal, choice: Resolution): Boolean = database.withTransaction {
        val matches = seen.state == TaskState.CONFLICT && meals.byLocalId(seen.localId)?.toModel() == seen
        if (matches) {
            val resolved = resolved(seen, choice)
            if (resolved == null) meals.delete(seen.localId) else meals.update(resolved.toEntity(zone()))
            status.bumpLocalChangeSeq()
        }
        matches
    }

    /** Pending changes and conflicts a logout would lose. */
    suspend fun unsyncedCount(): Int = views.countUnsynced()

    /** The kind of [meal]'s conflict as its server side is now (design D7 of meal-plan), or `null` without one. */
    fun conflictOf(meal: LocalMeal): TaskConflict? = if (meal.state == TaskState.CONFLICT) kindOf(meal) else null

    /** Why the meal may not be edited now, or `null` if it may. */
    private suspend fun check(meal: LocalMeal?, event: VEvent?): MealResult? = when {
        meal == null || meal.state == TaskState.DELETED || event == null -> MealResult.NotFound

        meal.state == TaskState.CONFLICT -> MealResult.InConflict

        else -> calendars.byLocalId(meal.calendarId)?.toModel()?.let(::refusal)
            ?: MealResult.Recurring.takeIf { event.recurring }
    }

    private suspend fun save(meal: LocalMeal) {
        meals.update(meal.toEntity(zone()))
        status.bumpLocalChangeSeq()
    }

    /** Applies [edit] to this event, with moves to the [slots] of the plan. */
    private fun VEvent.apply(edit: MealEdit, slots: SlotTimes) {
        when (edit) {
            is MealEdit.Rename -> summary = edit.title

            is MealEdit.SetServings -> edit.servings?.let { setServings(it, servingsWording(it)) } ?: clearServings()

            is MealEdit.Move -> {
                val times = times(zone())
                // An event from another app keeps its length; an all-day event becomes a meal of the usual length.
                val length = times?.takeUnless { it.allDay }?.let { Duration.between(it.start, it.end) }
                    ?: Duration.ofMinutes(SlotTimes.MEAL_MINUTES)
                val start = edit.date.atTime(slots.of(edit.slot)).atZone(zone())
                setTime(start, start.plus(length))
            }
        }
    }

    private companion object {
        const val DAYS_PER_WEEK = 7L
        val DAY: Duration = Duration.ofDays(1)

        fun refusal(calendar: PlanCalendar): MealResult? = when {
            calendar.state == PlanState.GONE -> MealResult.CalendarGone
            !calendar.writable -> MealResult.ReadOnly
            else -> null
        }

        fun period(first: LocalDate, end: LocalDate, zone: ZoneId): Pair<Instant, Instant> =
            first.atStartOfDay(zone).toInstant() to end.atStartOfDay(zone).toInstant()

        /** The bound moved by [days] days, as all-day events are stored at midnight UTC. */
        fun Instant.padded(days: Long): Long = plus(DAY.multipliedBy(days)).toEpochMilli()

        /** The meals of [rows] that overlap [from] to [to], placed on their days and slots. */
        fun place(
            rows: List<MealEntity>,
            slots: SlotTimes,
            from: Instant,
            to: Instant,
            zone: ZoneId,
            server: HttpUrl?,
        ): List<PlannedMeal> = rows.flatMap { row ->
            val occurrences = if (row.recurring) {
                row.shownEvent()?.occurrences(from, to, zone).orEmpty()
            } else {
                listOf(row.times(zone)).filter { it.overlaps(from, to) }
            }
            occurrences.flatMap { times ->
                days(
                    times,
                    from,
                    to,
                    zone,
                ).map { row.planned(times, it, slots, zone, server) }
            }
        }.sortedWith(compareBy({ it.date }, { it.slot?.ordinal ?: -1 }, { it.start }, { it.title.lowercase() }))

        /** The meal of [row] at its stored time. */
        fun first(row: MealEntity, slots: SlotTimes, zone: ZoneId, server: HttpUrl?): PlannedMeal {
            val times = row.times(zone)
            return row.planned(times, times.start.atZone(zone).toLocalDate(), slots, zone, server)
        }

        /** The days of [times] between [from] and [to]: every day an all-day event covers, else its start day. */
        fun days(times: EventTimes, from: Instant, to: Instant, zone: ZoneId): List<LocalDate> {
            val first = times.start.atZone(zone).toLocalDate()
            if (!times.allDay) return listOf(first)
            val last = times.end.minusNanos(1).atZone(zone).toLocalDate().coerceAtLeast(first)
            val start = maxOf(first, from.atZone(zone).toLocalDate())
            val end = minOf(last, to.minusNanos(1).atZone(zone).toLocalDate())
            return generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.toList()
        }

        /** The stored times of the row, with an all-day event's dates read in [zone]. */
        fun MealEntity.times(zone: ZoneId): EventTimes {
            val start = Instant.ofEpochMilli(checkNotNull(startAt))
            val end = Instant.ofEpochMilli(endAt ?: checkNotNull(startAt))
            return if (allDay) {
                EventTimes(start.inZone(zone), end.inZone(zone), allDay = true)
            } else {
                EventTimes(start, end, allDay = false)
            }
        }

        /** Midnight UTC of a date as midnight of that date in [zone]. */
        fun Instant.inZone(zone: ZoneId): Instant = atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant()

        fun MealEntity.shownEvent(): VEvent? = (localIcs ?: baseIcs)?.let { VEvent.parse(it) }

        fun MealEntity.planned(
            times: EventTimes,
            date: LocalDate,
            slots: SlotTimes,
            zone: ZoneId,
            server: HttpUrl?,
        ): PlannedMeal = PlannedMeal(
            localId = localId,
            title = title,
            servings = servings,
            recipeId = recipeId ?: server?.let { url?.let { link -> VEvent.recipeIdOf(link, it) } },
            date = date,
            slot = if (times.allDay) null else slots.slotOf(times.start.atZone(zone).toLocalTime()),
            start = times.start,
            end = times.end,
            allDay = times.allDay,
            recurring = recurring,
            state = state,
            conflict = conflict,
            uploadError = uploadError,
            pendingRecipeLocalId = pendingRecipeLocalId,
        )

        /** The conflict as the server's side has it now: gone means deleted there, present means changed there. */
        fun kindOf(seen: LocalMeal): TaskConflict? = when {
            seen.server == null && seen.conflict == TaskConflict.BOTH_CHANGED -> TaskConflict.DELETED_ON_SERVER
            seen.server != null && seen.conflict == TaskConflict.DELETED_ON_SERVER -> TaskConflict.BOTH_CHANGED
            else -> seen.conflict
        }

        /** The meal after [choice], or `null` when it is to be removed (design D7 of meal-plan). */
        fun resolved(seen: LocalMeal, choice: Resolution): LocalMeal? {
            val serverGone = seen.server == null
            val cleared = seen.copy(conflict = null, server = null, serverEtag = null, uploadError = null)
            val onServer = cleared.copy(base = seen.server, baseEtag = seen.serverEtag)
            return when (kindOf(seen)) {
                TaskConflict.DELETED_ON_SERVER -> when (choice) {
                    Resolution.KEEP_MINE -> cleared.copy(base = null, baseEtag = null, state = TaskState.CREATED)
                    Resolution.TAKE_SERVER -> null
                }

                TaskConflict.CHANGED_ON_SERVER_DELETED_HERE -> when {
                    serverGone -> null
                    choice == Resolution.KEEP_MINE -> onServer.copy(local = null, state = TaskState.DELETED)
                    else -> onServer.copy(local = null, state = TaskState.SYNCED)
                }

                else -> when (choice) {
                    Resolution.KEEP_MINE -> onServer.copy(state = TaskState.CHANGED)
                    Resolution.TAKE_SERVER -> onServer.copy(local = null, state = TaskState.SYNCED)
                }
            }
        }
    }
}

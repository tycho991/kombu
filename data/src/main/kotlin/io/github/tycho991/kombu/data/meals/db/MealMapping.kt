package io.github.tycho991.kombu.data.meals.db

import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.meals.SlotTimes
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.storedProblem
import io.github.tycho991.kombu.data.recipes.db.toStored
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private const val SECONDS_PER_MINUTE = 60

internal fun PlanCalendarEntity.toModel(): PlanCalendar = PlanCalendar(
    localId = localId,
    href = href,
    name = name,
    color = color,
    description = description,
    writable = writable,
    owned = owned,
    ctag = ctag,
    state = state,
    syncedFrom = syncedFrom,
    slots = SlotTimes(minutes(breakfast), minutes(lunch), minutes(dinner)),
    ownerName = ownerName,
    sharedByMe = sharedByMe,
)

internal fun PlanCalendar.toEntity(): PlanCalendarEntity = PlanCalendarEntity(
    localId = localId,
    href = href,
    name = name,
    color = color,
    description = description,
    writable = writable,
    owned = owned,
    ctag = ctag,
    state = state,
    syncedFrom = syncedFrom,
    breakfast = slots.breakfast.toSecondOfDay() / SECONDS_PER_MINUTE,
    lunch = slots.lunch.toSecondOfDay() / SECONDS_PER_MINUTE,
    dinner = slots.dinner.toSecondOfDay() / SECONDS_PER_MINUTE,
    ownerName = ownerName,
    sharedByMe = sharedByMe,
)

private fun minutes(value: Int): LocalTime = LocalTime.ofSecondOfDay(value.toLong() * SECONDS_PER_MINUTE)

internal fun MealEntity.toModel(): LocalMeal = LocalMeal(
    localId = localId,
    calendarId = calendarId,
    href = href,
    base = baseIcs,
    baseEtag = baseEtag,
    local = localIcs,
    state = state,
    conflict = conflict,
    server = serverIcs,
    serverEtag = serverEtag,
    uploadError = uploadError,
    localChangeAt = localChangeAt,
    pendingRecipeLocalId = pendingRecipeLocalId,
)

/**
 * The row for [this] meal; the extracted columns come from the version the app shows, with floating times read in
 * [zone]. All-day events keep their dates as midnight UTC (see [MealEntity.startAt]).
 */
internal fun LocalMeal.toEntity(zone: ZoneId): MealEntity {
    val shown = shown?.let { VEvent.parse(it) }
    val times = shown?.times(zone)
    val allDay = times?.allDay == true
    fun stored(instant: java.time.Instant): Long = if (allDay) {
        instant.atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    } else {
        instant.toEpochMilli()
    }
    return MealEntity(
        localId = localId,
        calendarId = calendarId,
        href = href,
        baseIcs = base,
        baseEtag = baseEtag,
        localIcs = local,
        state = state,
        conflict = conflict,
        serverIcs = server,
        serverEtag = serverEtag,
        uploadError = uploadError,
        localChangeAt = localChangeAt,
        pendingRecipeLocalId = pendingRecipeLocalId,
        uid = shown?.uid,
        title = shown?.summary.orEmpty(),
        startAt = times?.start?.let(::stored),
        endAt = times?.end?.let(::stored),
        allDay = allDay,
        recurring = shown?.recurring == true,
        recipeId = shown?.recipe(),
        url = shown?.url,
        servings = shown?.servings,
        readable = shown != null,
    )
}

internal fun MealSyncStatusEntity.problemOrNull(): SyncProblem? = problem?.let { storedProblem(it, problemDetail) }

internal fun MealSyncStatusEntity.withProblem(problem: SyncProblem): MealSyncStatusEntity {
    val (kind, detail) = problem.toStored()
    return copy(problem = kind, problemDetail = detail)
}

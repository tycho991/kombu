package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.tasks.TaskState
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The fixed clock of the meal tests: Wednesday, 2 December 2026. */
internal val mealClock: Clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC)

internal val berlin: ZoneId = ZoneId.of("Europe/Berlin")

internal val server = "https://cloud.example.org/".toHttpUrl()

/** The Monday of the week of [mealClock]. */
internal val monday: LocalDate = LocalDate.of(2026, 11, 30)

internal const val PLAN_HREF = "https://cloud.example.org/remote.php/dav/calendars/alex/essensplan/"

internal fun planCalendar(href: String = PLAN_HREF): PlanCalendar = PlanCalendar(
    href = href,
    name = "Essensplan",
    color = 0xFF2E7D32.toInt(),
    description = null,
    writable = true,
    owned = true,
)

internal fun wording(count: Int): String = if (count == 1) "1 serving" else "$count servings"

internal fun at(text: String) = LocalDateTime.parse(text).atZone(berlin)

/** An invented meal at [start], lasting 30 minutes, as Kombu writes it. */
internal fun mealIcs(uid: String, title: String, start: String, edit: VEvent.() -> Unit = {}): String =
    VEvent.create(uid, title, at(start), at(start).plusMinutes(30), mealClock).apply(edit).toIcs()

internal fun syncedMeal(calendarId: Long, uid: String, title: String, start: String): LocalMeal = LocalMeal(
    calendarId = calendarId,
    href = "$PLAN_HREF$uid.ics",
    base = mealIcs(uid, title, start),
    baseEtag = "\"$uid-1\"",
    state = TaskState.SYNCED,
)

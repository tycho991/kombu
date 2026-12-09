package io.github.tycho991.kombu.data.meals

import java.time.LocalTime
import java.util.Locale

/**
 * The line of the plan calendar's description that holds the slot times (design D3 of meal-plan), such as
 * `Kombu meal times: 08:00, 12:30, 18:30` or `Kombu-Essenszeiten: 08:00, 12:30, 18:30`. Only the `Kombu` prefix and
 * the three times are read, so a line written in any language counts.
 */
object SlotTimesLine {
    private const val TIME = """(\d{1,2}):(\d{2})"""
    private val LINE = Regex("""\s*Kombu[^:\n]*:\s*$TIME\s*,\s*$TIME\s*,\s*$TIME\s*""")

    /** The slot times of [description], or [SlotTimes.DEFAULT] without a readable line. */
    fun read(description: String?): SlotTimes =
        description?.lines()?.firstNotNullOfOrNull(::timesOf) ?: SlotTimes.DEFAULT

    /**
     * The [description] with the slot times line for [times], written with [label] such as `Kombu meal times`: it
     * replaces the first slot times line, removes any other, or comes last. Every other line stays as it was.
     */
    fun write(description: String?, times: SlotTimes, label: String): String {
        val line = "$label: ${times.breakfast.text()}, ${times.lunch.text()}, ${times.dinner.text()}"
        val lines = description?.lines()?.takeIf { description.isNotEmpty() }.orEmpty()
        val first = lines.indexOfFirst { LINE.matches(it) }
        return if (first < 0) {
            (lines + line).joinToString("\n")
        } else {
            lines.mapIndexedNotNull { index, text ->
                when {
                    index == first -> line
                    LINE.matches(text) -> null
                    else -> text
                }
            }.joinToString("\n")
        }
    }

    private fun timesOf(line: String): SlotTimes? {
        val times = LINE.matchEntire(line)?.groupValues?.drop(1)?.map(String::toInt)?.chunked(2)
            ?.mapNotNull { (hour, minute) ->
                if (hour in 0..MAX_HOUR && minute in 0..MAX_MINUTE) LocalTime.of(hour, minute) else null
            }
        return times?.takeIf { it.size == SLOTS && it[0] < it[1] && it[1] < it[2] }
            ?.let { (breakfast, lunch, dinner) -> SlotTimes(breakfast, lunch, dinner) }
    }

    private fun LocalTime.text(): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

    private const val SLOTS = 3
    private const val MAX_HOUR = 23
    private const val MAX_MINUTE = 59
}

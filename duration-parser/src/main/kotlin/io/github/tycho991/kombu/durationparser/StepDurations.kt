package io.github.tycho991.kombu.durationparser

import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * A duration found in a recipe step, such as `10–15 Min.` in `10–15 Min. köcheln lassen`.
 *
 * @property start the index of the first character of the finding in the step text.
 * @property end the index after its last character, so that `text == step.substring(start, end)`.
 * @property text the finding as written in the step.
 * @property min the duration, or the lower bound of a range.
 * @property max the upper bound of a range such as `10–15 Min.`, or `null` for a single duration.
 */
public data class StepDuration(val start: Int, val end: Int, val text: String, val min: Duration, val max: Duration?)

/**
 * Finds durations in the free text of recipe steps, in German and English, so that a cooking timer can be offered
 * for each of them.
 *
 * Recognised are seconds, minutes and hours after a number, with or without a space:
 *
 * - numbers: integers, decimals with a comma or a point (`1,5 Std.`), fractions (`1/2`), mixed numbers
 *   (`1 1/2 Stunden`) and `½`, `¼`, `¾`, alone or after an integer;
 * - ranges with `-`, `–`, `bis` or `to` and the unit after the second number (`10–15 Min.`);
 * - units: `Sek.`, `Sekunde(n)`, `sec`, `secs`, `second(s)`; `Min.`, `min`, `mins`, `Minute(n)`, `minute(s)`;
 *   `Std.`, `Stunde(n)`, `h`, `hr(s)`, `hour(s)`;
 * - hours directly followed by minutes, joined by a space, a comma, `und` or `and`, as one duration
 *   (`1 Std. 30 Min.`, `2h, 30 Min.`);
 * - the word forms `eine Stunde`, `einer Stunde`, `eine halbe Stunde`, `einer halben Stunde`,
 *   `eine Viertelstunde`, `einer Viertelstunde`, `an hour`, `one hour`, `half an hour` and
 *   `a quarter of an hour`.
 *
 * A number must not follow a letter or a digit (`B12`, `Schritt2`), and the unit must end at a word boundary.
 * Temperatures, lengths and other numbers are not durations. Durations of zero and durations longer than 24 hours
 * are left out. The object is stateless and thread-safe, and [find] never throws.
 */
public object StepDurations {
    private const val NUMBER =
        """(?:\d+\s+\d+/\d+|\d+\s*[½¼¾]|\d+/\d+|\d+(?:[.,]\d+)?|[½¼¾])"""
    private const val SECONDS = """(sekunden|sekunde|sek\.?|seconds|second|secs|sec)"""
    private const val MINUTES = """(minuten|minutes|minute|mins|min\.?)"""
    private const val HOURS = """(stunden|stunde|std\.?|hours|hour|hrs|hr|h)"""

    private val MEASURED = Regex(
        """(?<![\p{L}\d.,/])($NUMBER)(?:\s*(?:-|–|—|bis|to)\s*($NUMBER))?\s*(?:$SECONDS|$MINUTES|$HOURS)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )
    private const val NUMBER_GROUP = 1
    private const val UPPER_GROUP = 2
    private const val SECONDS_GROUP = 3
    private const val MINUTES_GROUP = 4

    private val WORD_FORMS: List<Pair<String, Duration>> = listOf(
        "einer halben stunde" to 30.minutes,
        "eine halbe stunde" to 30.minutes,
        "einer viertelstunde" to 15.minutes,
        "eine viertelstunde" to 15.minutes,
        "einer stunde" to 1.hours,
        "eine stunde" to 1.hours,
        "a quarter of an hour" to 15.minutes,
        "half an hour" to 30.minutes,
        "an hour" to 1.hours,
        "one hour" to 1.hours,
    )
    private val WORDS = Regex(
        WORD_FORMS.joinToString("|", prefix = """(?<![\p{L}])(""", postfix = """)(?![\p{L}])""") {
            Regex.escape(it.first).replace(" ", """\E\s+\Q""")
        },
        RegexOption.IGNORE_CASE,
    )
    private val JOINER = Regex("""\s+|\s*,\s*|\s*,?\s*(?:und|and)\s+""", RegexOption.IGNORE_CASE)
    private val LONGEST = 24.hours
    private val FRACTIONS = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75)

    /** The durations in [text] in the order they appear, each with its position. */
    public fun find(text: String): List<StepDuration> {
        val measured = joinHoursAndMinutes(text, MEASURED.findAll(text).mapNotNull(::measured).toList())
        val words = WORDS.findAll(text).mapNotNull { match ->
            val duration = WORD_FORMS.firstOrNull { (phrase, _) ->
                match.value.lowercase().split(Regex("""\s+""")).joinToString(" ") == phrase
            }?.second ?: return@mapNotNull null
            Finding(match.range.first, match.range.last + 1, duration, null, isHours = false, isMinutes = false)
        }
        return (measured + words)
            .sortedWith(compareBy({ it.start }, { -it.end }))
            .fold(mutableListOf<Finding>()) { kept, finding ->
                if (kept.none { it.end > finding.start }) kept += finding
                kept
            }.filter { it.min > Duration.ZERO && (it.max ?: it.min) <= LONGEST }
            .map { StepDuration(it.start, it.end, text.substring(it.start, it.end), it.min, it.max) }
    }

    private class Finding(
        val start: Int,
        val end: Int,
        val min: Duration,
        val max: Duration?,
        val isHours: Boolean,
        val isMinutes: Boolean,
    )

    private fun measured(match: MatchResult): Finding? {
        val unit = when {
            match.groups[SECONDS_GROUP] != null -> 1.seconds
            match.groups[MINUTES_GROUP] != null -> 1.minutes
            else -> 1.hours
        }
        val lower = number(match.groupValues[NUMBER_GROUP]) ?: return null
        val upper = match.groups[UPPER_GROUP]?.value?.let(::number)
        val max = upper?.takeIf { it > lower }?.let { unit * it }
        return Finding(
            start = match.range.first,
            end = match.range.last + 1,
            min = (unit * lower).roundedToSeconds(),
            max = max?.roundedToSeconds(),
            isHours = unit == 1.hours && upper == null,
            isMinutes = unit == 1.minutes && upper == null,
        )
    }

    /** `1 Std. 30 Min.` and `1 hour and 20 minutes` are one duration, not two. */
    private fun joinHoursAndMinutes(text: String, findings: List<Finding>): List<Finding> {
        val joined = mutableListOf<Finding>()
        for (finding in findings) {
            val previous = joined.lastOrNull()
            val adjacent = previous != null && previous.isHours && finding.isMinutes &&
                JOINER.matches(text.substring(previous.end, finding.start))
            if (adjacent) {
                joined[joined.lastIndex] = Finding(
                    previous.start,
                    finding.end,
                    previous.min + finding.min,
                    null,
                    isHours = false,
                    isMinutes = false,
                )
            } else {
                joined += finding
            }
        }
        return joined
    }

    /** The value of a number as written, or `null` when it cannot be read, such as a fraction over zero. */
    private fun number(written: String): Double? {
        val parts = written.trim().split(Regex("""\s+"""))
        val glued = parts.size == 1 && written.length > 1 && written.last() in FRACTIONS
        return when {
            parts.size == 2 -> plain(parts[0])?.let { whole -> part(parts[1])?.let { whole + it } }
            glued -> plain(written.dropLast(1).trim())?.let { it + FRACTIONS.getValue(written.last()) }
            else -> part(written)
        }
    }

    private fun part(written: String): Double? = plain(written) ?: fraction(written)

    private fun plain(written: String): Double? =
        FRACTIONS[written.singleOrNull()] ?: written.replace(',', '.').toDoubleOrNull()

    private fun fraction(written: String): Double? {
        val parts = written.split('/').takeIf { it.size == 2 }
        val over = parts?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }
        return over?.let { parts[0].toDoubleOrNull()?.div(it) }
    }

    private fun Duration.roundedToSeconds(): Duration = inWholeMilliseconds.let { millis ->
        (millis / MILLIS_PER_SECOND.toDouble()).roundToLong().seconds
    }

    private const val MILLIS_PER_SECOND = 1_000L
}

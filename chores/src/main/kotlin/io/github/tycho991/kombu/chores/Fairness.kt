package io.github.tycho991.kombu.chores

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One completion of a chore, as the fairness view counts it (spec household-chores "Completion entries"). */
public data class Completion(
    /** The login name of the person who did it; `null` for a completion from another app. */
    public val login: String?,
    /** The display name stored with the completion, or `null`. */
    public val displayName: String?,
    /** When the chore was done. */
    public val doneAt: Instant,
    /** The effort of the chore at that time. */
    public val effort: Effort,
)

/** One person's part of the fairness view. */
public data class FairShare(
    /** The person's login name; `null` for the completions from other apps. */
    public val login: String?,
    /** The display name of the person's newest completion, else the login name; `null` for other apps. */
    public val name: String?,
    /** How many completions the person has in the period. */
    public val count: Int,
    /** The person's share of the total effort, from `0` to `1`. */
    public val share: Double,
)

/**
 * How the chores of the last [DAYS] days were shared (spec household-chores "Fairness view", design D11): per
 * person, weighted by [Effort.weight], with the completions from other apps as one group.
 */
public object Fairness {
    /** The number of days the view covers, today included. */
    public const val DAYS: Int = 28

    /**
     * The shares of the [completions] done in the last [DAYS] days up to [today] in [zone], the largest share
     * first, and the group of other apps last.
     */
    public fun of(completions: List<Completion>, today: LocalDate, zone: ZoneId): List<FairShare> {
        val first = today.minusDays(DAYS - 1L)
        val counted = completions.filter { it.doneAt.atZone(zone).toLocalDate() in first..today }
        val total = counted.sumOf { it.effort.weight }
        if (total == 0) return emptyList()
        return counted.groupBy { it.login }.map { (login, own) ->
            val newest = own.maxBy { it.doneAt }
            FairShare(
                login = login,
                name = login?.let { newest.displayName?.takeIf(String::isNotBlank) ?: it },
                count = own.size,
                share = own.sumOf { it.effort.weight }.toDouble() / total,
            )
        }.sortedWith(compareBy<FairShare> { it.login == null }.thenByDescending { it.share }.thenBy { it.name })
    }
}

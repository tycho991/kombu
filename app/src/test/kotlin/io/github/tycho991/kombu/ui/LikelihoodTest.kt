package io.github.tycho991.kombu.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 3.2 of thumb-reach-layout: the likelihood with a half-life of 30 days (design D6); task 3.1 of
 * unified-input-bar: the recipes' weights from planned meals and cooking starts (design D5).
 */
class LikelihoodTest {
    @Test
    fun oftenBeatsOnce() {
        val sixWeeks = (1..6).map { NOW - it * WEEK }

        assertTrue(likelihood(sixWeeks, NOW) > likelihood(listOf(NOW - DAY), NOW))
    }

    @Test
    fun halfAfterThirtyDays() {
        assertEquals(1.0, likelihood(listOf(NOW), NOW), DELTA)
        assertEquals(0.5, likelihood(listOf(NOW - HALF_LIFE_MILLIS), NOW), DELTA)
        assertEquals(0.75, likelihood(listOf(NOW - HALF_LIFE_MILLIS, NOW - 2 * HALF_LIFE_MILLIS), NOW), DELTA)
    }

    @Test
    fun aDateAheadCountsByItsDistance() {
        assertEquals(likelihood(listOf(NOW - 3 * DAY), NOW), likelihood(listOf(NOW + 3 * DAY), NOW), DELTA)
    }

    @Test
    fun emptyGivesZero() {
        assertEquals(0.0, likelihood(emptyList(), NOW), 0.0)
    }

    @Test
    fun plannedAndCookedCountAlike() {
        val weights = recipeWeights(
            planned = mapOf(1L to listOf(NOW + DAY), 2L to listOf(NOW + WEEK)),
            cooked = mapOf(2L to listOf(NOW - WEEK), 3L to listOf(NOW - DAY)),
            now = NOW,
        )

        assertEquals(setOf(1L, 2L, 3L), weights.keys)
        assertEquals(weights.getValue(1L), weights.getValue(3L), DELTA)
        assertEquals(likelihood(listOf(NOW + WEEK, NOW - WEEK), NOW), weights.getValue(2L), DELTA)
    }

    @Test
    fun noTimesNoWeights() {
        assertEquals(emptyMap<Long, Double>(), recipeWeights(emptyMap(), emptyMap(), NOW))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val WEEK = 7 * DAY
        const val NOW = 1_800_000_000_000L
        const val DELTA = 1e-9
    }
}

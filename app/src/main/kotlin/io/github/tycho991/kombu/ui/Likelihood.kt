package io.github.tycho991.kombu.ui

import kotlin.math.abs
import kotlin.math.pow

/** After this time, an event counts half as much (design D6 of thumb-reach-layout). */
const val HALF_LIFE_MILLIS: Long = 30L * 24 * 60 * 60 * 1000

/**
 * How likely something happens again, from the [times] it happened or is planned, in epoch milliseconds: the sum over
 * the times, each counting half as much for every 30 days between it and [now], before or after (specs "Most likely
 * items" and "Recipe suggestions"). No times give 0.
 */
fun likelihood(times: Collection<Long>, now: Long): Double =
    times.sumOf { 0.5.pow(abs(now - it).toDouble() / HALF_LIFE_MILLIS) }

/**
 * The weight of each recipe for the recipe suggestions, from its [planned] meals and its [cooked] starts, each a map
 * from the recipe's local id to the times in epoch milliseconds (spec "Recipe suggestions", design D5 of
 * unified-input-bar). Planned and cooked times count alike; a recipe with neither is left out.
 */
fun recipeWeights(planned: Map<Long, List<Long>>, cooked: Map<Long, List<Long>>, now: Long): Map<Long, Double> =
    (planned.keys + cooked.keys).associateWith { likelihood(planned[it].orEmpty() + cooked[it].orEmpty(), now) }

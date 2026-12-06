package io.github.tycho991.kombu.chores

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Task 1.3 of household-chores: the fairness view (spec household-chores "Fairness view"). */
class FairnessTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2027, 5, 20)

    private fun done(login: String?, daysAgo: Long, effort: Effort, name: String? = login?.uppercase()) =
        Completion(login, name, today.minusDays(daysAgo).atTime(12, 0).toInstant(zone), effort)

    @Test
    fun twoPeople() {
        val completions = List(3) { done("alex", it.toLong(), Effort.LIGHT, "Alex") } +
            done("sam", 1, Effort.HEAVY, "Sam") + done("sam", 2, Effort.MEDIUM, "Sam")
        val shares = Fairness.of(completions, today, zone)
        assertEquals(
            listOf(FairShare("sam", "Sam", 2, 0.625), FairShare("alex", "Alex", 3, 0.375)),
            shares,
        )
    }

    @Test
    fun olderCompletionsAreNotCounted() {
        val shares = Fairness.of(listOf(done("alex", 27, Effort.LIGHT), done("sam", 28, Effort.HEAVY)), today, zone)
        assertEquals(listOf("alex"), shares.map { it.login })
    }

    @Test
    fun completionsFromOtherAppsFormOneGroupAtTheEnd() {
        val shares = Fairness.of(
            listOf(done(null, 0, Effort.HEAVY), done(null, 1, Effort.HEAVY), done("alex", 0, Effort.LIGHT)),
            today,
            zone,
        )
        assertEquals(FairShare("alex", "ALEX", 1, 1.0 / 7), shares.first())
        assertEquals(FairShare(null, null, 2, 6.0 / 7), shares.last())
    }

    @Test
    fun theNewestDisplayNameIsShown() {
        val shares = Fairness.of(
            listOf(done("alex", 3, Effort.LIGHT, "Alex"), done("alex", 1, Effort.LIGHT, "Alexandra")),
            today,
            zone,
        )
        assertEquals("Alexandra", shares.single().name)
    }

    @Test
    fun withoutDisplayNameTheLoginNameIsShown() {
        assertEquals("alex", Fairness.of(listOf(done("alex", 0, Effort.LIGHT, " ")), today, zone).single().name)
    }

    @Test
    fun futureCompletionsAreNotCounted() {
        assertTrue(Fairness.of(listOf(done("alex", -1, Effort.LIGHT)), today, zone).isEmpty())
    }

    @Test
    fun noCompletionsGiveNoShares() {
        assertTrue(Fairness.of(emptyList(), today, zone).isEmpty())
    }
}

package io.github.tycho991.kombu.stores

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Task 3.1 of store-order: the places of categories ticked off in a visit (spec "Learning the order of a store"). */
class StoreOrderLearnerTest {
    private val learner = StoreOrderLearner()

    @Test
    fun aVisitGivesEachNewCategoryTheNextPlace() {
        assertEquals(0, learner.place(1, "way/456", 7, "Obst & Gemüse"))
        assertNull(learner.place(1, "way/456", 7, "Obst & Gemüse"))
        assertEquals(1, learner.place(1, "way/456", 7, "Kühlregal"))
        assertEquals(2, learner.place(1, "way/456", 7, "Tiefkühl"))
    }

    @Test
    fun onlyTheFirstTickOfACategoryCountsIgnoringCase() {
        assertEquals(0, learner.place(1, "way/456", 7, "Kühlregal"))
        assertNull(learner.place(1, "way/456", 7, " kühlregal "))
        assertNull(learner.place(1, "way/456", 7, " "))
        assertEquals(1, learner.place(1, "way/456", 7, "Tiefkühl"))
    }

    @Test
    fun aNewVisitOrStoreStartsAtPlaceZero() {
        learner.place(1, "way/456", 7, "Obst & Gemüse")
        assertEquals(1, learner.place(1, "way/456", 7, "Kühlregal"))

        assertEquals(0, learner.place(2, "way/456", 7, "Kühlregal"))
        assertEquals(0, learner.place(2, "node/123", 7, "Kühlregal"))
    }

    @Test
    fun eachListCountsItsOwnTicks() {
        assertEquals(0, learner.place(1, "way/456", 7, "Kühlregal"))
        assertEquals(0, learner.place(1, "way/456", 8, "Tiefkühl"))
        assertEquals(1, learner.place(1, "way/456", 7, "Tiefkühl"))
        assertEquals(1, learner.place(1, "way/456", 8, "Kühlregal"))
    }
}

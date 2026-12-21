package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.LinkedStore
import io.github.tycho991.kombu.data.tasks.StoreSettings
import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.OverpassFailure
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tasks 7.9 to 7.16 of store-detection: the spec "The store of a visit" after the reviews before v0.2.0-dev.31 (the
 * hour without a position or an answer, an answer at its place, turning on again), on fake positions and shops.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreVisitTest {
    private val settings = MutableStateFlow(StoreSettings(enabled = true, agreedHost = "overpass-api.de"))
    private val links = MutableStateFlow<List<LinkedStore>>(emptyList())
    private val location = FakeLocation()
    private val shops = FakeShops()
    private var clock = 0L
    private val stored = FakeShopBlockStore()
    private val detector = StoreDetector(settings, links, location, shops, stored) { clock }

    // Invented places; the bakery is 40 m east of the market, the other place about 300 m north.
    private val markt = GeoPoint(52.5200, 13.4050)
    private val baeckerei = GeoPoint(52.5200, 13.40559)
    private val elsewhere = GeoPoint(52.5227, 13.4050)

    private fun link(listId: Long, at: Long) = LinkedStore(
        listId = listId,
        id = "way/456",
        name = "Markt am Platz",
        address = "Hauptstraße 1",
        latitude = markt.latitude,
        longitude = markt.longitude,
        radiusMeters = 60,
        linkedAt = at,
    )

    /** A detection while Kombu stays in the foreground, a minute after the last. */
    private suspend fun later() {
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = false)
    }

    private fun shop(number: Long, name: String, point: GeoPoint, radius: Int = 40) =
        ShopCandidate(StoreId(ElementType.NODE, number), name, null, point, radius)

    @Test
    fun aVisitEndsAfterAnHourWithoutAPosition() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = true)
        val visit = detector.visit.value.number
        clock += VISIT_GAP_MILLIS - 1
        detector.detect(arrival = true)
        assertEquals(visit, detector.visit.value.number)
        assertEquals(1, arrivals.size)

        // The next day, with the process still alive.
        clock += VISIT_GAP_MILLIS
        detector.detect(arrival = true)

        assertNotEquals(visit, detector.visit.value.number)
        assertEquals(2, arrivals.size)
    }

    @Test
    fun aChoiceWhileTheShopsLoadHoldsAfterTheLookup() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        location.fix = Fix(52.5200, 13.40530, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        assertNull(slow.visit.value.store)
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        slow.choose(market)
        val visit = slow.visit.value.number

        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()

        assertEquals("Markt am Platz", slow.visit.value.store?.name)
        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)
        assertEquals(visit, slow.visit.value.number)
        assertEquals(listOf("Bäckerei Korn"), slow.visit.value.nearby.map { it.name })
        // The next position at the same place continues the visit.
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)
        assertEquals("Markt am Platz", slow.visit.value.store?.name)
        assertEquals(visit, slow.visit.value.number)
    }

    @Test
    fun notInAStoreWhileTheShopsLoadHoldsAfterTheLookup() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        location.fix = Fix(52.5200, 13.40530, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.notInStore()

        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()

        assertEquals(VisitSource.NOT_IN_STORE, slow.visit.value.source)
        assertNull(slow.visit.value.store)
    }

    @Test
    fun aVisitEndsAfterAnHourAlsoWithoutANewPosition() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = true)
        assertEquals("Markt am Platz", detector.visit.value.store?.name)

        // The next day, indoors without a fix.
        location.fix = null
        clock += VISIT_GAP_MILLIS
        detector.detect(arrival = true)

        assertEquals(Visit(), detector.visit.value)
    }

    @Test
    fun aChoiceFromBeforeTheLookupGoesTheUsualWay() = runTest {
        // A shop nothing matched, chosen by hand.
        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 10.0)
        later()
        assertNull(detector.visit.value.matched)
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        detector.choose(market)
        val visit = detector.visit.value.number

        // Then in a block not loaded yet, where the lookup finds a shop.
        val far = GeoPoint(52.5600, 13.4050)
        shops.result = OverpassResult.Shops(listOf(shop(3, "Getränke Eck", far)))
        location.fix = Fix(far.latitude, far.longitude, 10.0)
        later()

        assertEquals("Getränke Eck", detector.visit.value.store?.name)
        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertNotEquals(visit, detector.visit.value.number)
    }

    @Test
    fun aChoiceHoldsAtItsPlaceWhenTheShopsLoadLater() = runTest {
        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        location.fix = Fix(52.5200, 13.40530, 10.0)
        later()
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        detector.choose(market)
        val visit = detector.visit.value.number

        // After the back-off, the same place is looked up again and a shop matches there.
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei)))
        clock += LOOKUP_BACKOFF_MILLIS
        detector.detect(arrival = false)

        assertEquals("Bäckerei Korn", detector.visit.value.nearby.single().name)
        assertEquals("Markt am Platz", detector.visit.value.store?.name)
        assertEquals(visit, detector.visit.value.number)
    }

    @Test
    fun anAnswerCountsAsActivityForTheHour() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = true)
        clock += VISIT_GAP_MILLIS - MIN_READ_INTERVAL_MILLIS
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        detector.choose(market)

        location.fix = null
        clock += 2 * MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = false)

        assertEquals("Markt am Platz", detector.visit.value.store?.name)
        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)
    }

    @Test
    fun anAnswerAfterTheHourGoesOnWithTheFirstPosition() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = false)
        location.fix = null
        clock += VISIT_GAP_MILLIS
        detector.detect(arrival = false)
        assertEquals(Visit(), detector.visit.value)

        detector.notInStore()
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = true)

        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)
        assertNull(detector.visit.value.store)
        assertTrue(arrivals.isEmpty())
    }

    @Test
    fun anInaccurateFixInTheShopNextDoorEndsAChoice() = runTest {
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei, radius = 10)))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        detector.choose(market)

        // 40 m away in the bakery, with an accuracy of 50 m indoors.
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 50.0)
        later()
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        later()

        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertEquals("Bäckerei Korn", detector.visit.value.store?.name)
    }

    @Test
    fun aChoiceWhileTheShopsLoadHoldsWithoutAccuracy() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        location.fix = Fix(52.5200, 13.40530, Double.NaN)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.choose(KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60))

        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()

        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)
    }

    @Test
    fun aChoiceHeldAtItsPlaceEndsInTheShopNextDoor() = runTest {
        // Two shops 34 m apart; the user chose the first 10 m from its center.
        val first = GeoPoint(52.5200, 13.4050)
        val second = GeoPoint(52.5200, 13.4055)
        shops.result = OverpassResult.Shops(listOf(shop(1, "Erster", first, 15), shop(2, "Zweiter", second, 15)))
        location.fix = Fix(52.5200, 13.40515, 5.0)
        later()
        assertEquals("Erster", detector.visit.value.store?.name)
        detector.choose(checkNotNull(detector.visit.value.store))

        // 14 m on, the second shop matches; still the place of the choice.
        location.fix = Fix(52.5200, 13.40535, 5.0)
        later()
        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)
        // Inside the second shop, away from the place.
        location.fix = Fix(second.latitude, second.longitude, 5.0)
        later()

        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertEquals("Zweiter", detector.visit.value.store?.name)
    }

    @Test
    fun anAnswerWithoutAPlaceTakesTheFirstPositionAsItsPlace() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        slow.notInStore()
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()

        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()

        assertEquals(VisitSource.NOT_IN_STORE, slow.visit.value.source)
        assertNull(slow.visit.value.store)
    }

    @Test
    fun anOldPositionIsNoPlaceOfAnAnswer() = runTest {
        // At home, 50 minutes ago.
        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 10.0)
        later()
        clock += 50 * 60_000L
        location.fix = null
        val market = KnownStore(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)
        detector.choose(market)
        assertNull(detector.visit.value.answeredAt)

        // In the store, where the shops load and the bakery matches.
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei)))
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 10.0)
        later()

        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)
        assertEquals("Markt am Platz", detector.visit.value.store?.name)
    }

    @Test
    fun turningOnAgainReadsAPositionAtOnce() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals(1, location.reads)

        detector.forget()
        detector.detect(arrival = false)

        assertEquals(2, location.reads)
    }

    // Task 7.13

    private val marketShop = ShopCandidate(StoreId(ElementType.WAY, 456), "Markt am Platz", null, markt, 60)

    /** 25 m east of the market's center, still inside it. */
    private val inTheMarket = Fix(52.5200, 13.40537, 5.0)

    @Test
    fun aFixTooInaccurateToMatchKeepsAnAnswer() = runTest {
        shops.result = OverpassResult.Shops(listOf(marketShop))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        detector.choose(checkNotNull(detector.visit.value.store))
        val visit = detector.visit.value.number

        location.fix = Fix(52.5200, 13.40551, 150.0)
        later()
        location.fix = Fix(52.5200, 13.40551, Double.NaN)
        later()

        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)
        assertEquals(visit, detector.visit.value.number)
    }

    @Test
    fun walkingThroughTheChosenStoreKeepsTheVisit() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.choose(KnownStore(marketShop.id, marketShop.name, null, markt, 60))
        answer.complete(OverpassResult.Shops(listOf(marketShop)))
        detection.join()
        val visit = slow.visit.value.number

        location.fix = inTheMarket
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)

        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)
        assertEquals(visit, slow.visit.value.number)
    }

    @Test
    fun notInAStoreWhileTheShopsLoadHoldsThroughTheStore() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.notInStore()
        answer.complete(OverpassResult.Shops(listOf(marketShop)))
        detection.join()

        location.fix = inTheMarket
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)

        assertEquals(VisitSource.NOT_IN_STORE, slow.visit.value.source)
        assertNull(slow.visit.value.store)
    }

    @Test
    fun aLatePositionIsNoPlaceOfAnAnswer() = runTest {
        // Indoors without a fix for a while, the user chooses the market.
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        location.fix = null
        clock += 5 * MIN_READ_INTERVAL_MILLIS
        detector.choose(KnownStore(marketShop.id, marketShop.name, null, markt, 60))

        // Half an hour later, in another shop far away.
        val far = GeoPoint(52.5600, 13.4050)
        shops.result = OverpassResult.Shops(listOf(shop(3, "Getränke Eck", far)))
        clock += 30 * 60_000L
        location.fix = Fix(far.latitude, far.longitude, 10.0)
        detector.detect(arrival = false)

        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertEquals("Getränke Eck", detector.visit.value.store?.name)
    }

    // Task 7.14

    @Test
    fun aChoiceWhileTheShopsLoadEndsInTheNearerShop() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        // 23 m from the bakery's center, which this fix of 20 m still matches once the shops are loaded.
        location.fix = Fix(52.5200, 13.40525, 20.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.choose(KnownStore(marketShop.id, marketShop.name, null, markt, 60))
        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei, radius = 10))))
        detection.join()
        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)

        // Into the bakery, 23 m from the place of the choice.
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)

        assertEquals(VisitSource.DETECTED, slow.visit.value.source)
        assertEquals("Bäckerei Korn", slow.visit.value.store?.name)
    }

    @Test
    fun aJitteredMatchAtThePlaceIsNotTaken() = runTest {
        // The shops are known and nothing matches where the user says "Not in a store".
        val small = GeoPoint(52.5200, 13.40560)
        shops.result = OverpassResult.Shops(listOf(shop(2, "Kiosk", small, radius = 8)))
        location.fix = Fix(52.5200, 13.40530, 5.0)
        later()
        assertNull(detector.visit.value.matched)
        detector.notInStore()

        // A fix 10 m on just matches the kiosk; then the user walks into it.
        location.fix = Fix(52.5200, 13.40545, 5.0)
        later()
        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)
        location.fix = Fix(small.latitude, small.longitude, 5.0)
        later()

        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertEquals("Kiosk", detector.visit.value.store?.name)
    }

    @Test
    fun anInaccurateFixOpensNoListForAChosenStore() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 10.0)
        later()
        detector.choose(KnownStore(marketShop.id, "Markt am Platz", null, markt, 60, links.value))

        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 150.0)
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = true)

        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)
        assertTrue(arrivals.isEmpty())
    }

    // Task 7.15

    @Test
    fun notInAStoreAfterTheHourHoldsThroughTheStore() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        shops.result = OverpassResult.Shops(listOf(marketShop))
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        detector.detect(arrival = false)
        location.fix = null
        clock += VISIT_GAP_MILLIS
        detector.detect(arrival = false)

        detector.notInStore()
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = true)
        location.fix = inTheMarket
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = true)

        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)
        assertTrue(arrivals.isEmpty())
    }

    @Test
    fun aMatchWhileTheShopsStayUnknownIsNotTaken() = runTest {
        // Offline: nothing matches at the place, and "Not in a store".
        links.value = listOf(link(1, 10))
        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        // 70 m from the market's center, just outside its 60 m and the fix's 5 m.
        location.fix = Fix(52.5200, 13.40603, 5.0)
        later()
        assertNull(detector.visit.value.matched)
        detector.notInStore()

        // Within the back-off, 9 m on, the linked market just matches; then the user walks into it.
        location.fix = Fix(52.5200, 13.40590, 5.0)
        later()
        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)
        assertNull(detector.visit.value.matched)
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        later()

        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
        assertEquals("Markt am Platz", detector.visit.value.store?.name)
    }

    @Test
    fun anInaccurateFixLeavesWhatIsKnownAboutThePlace() = runTest {
        val small = GeoPoint(52.5200, 13.40560)
        shops.result = OverpassResult.Shops(listOf(shop(2, "Kiosk", small, radius = 8)))
        location.fix = Fix(52.5200, 13.40530, 5.0)
        later()
        detector.notInStore()
        assertFalse(detector.visit.value.blind)

        // A wild fix far away, in a cell whose lookup fails.
        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        location.fix = Fix(52.6000, 13.4050, 150.0)
        later()

        assertFalse(detector.visit.value.blind)
    }

    // Task 7.16

    @Test
    fun notInAStoreWithoutAPlaceIgnoresAnOlderMatchElsewhere() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        // The visit shows the bakery, and no position came for five minutes.
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei, radius = 10), marketShop))
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        later()
        assertEquals("Bäckerei Korn", detector.visit.value.store?.name)
        location.fix = null
        clock += 5 * MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = false)

        // In the market, linked now, "Not in a store"; then through the market.
        links.value = listOf(link(1, 10))
        detector.notInStore()
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = true)
        location.fix = Fix(52.5200, 13.40463, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        detector.detect(arrival = true)

        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)
        assertTrue(arrivals.isEmpty())
    }

    @Test
    fun notInAStoreWithoutAPlaceTakesTheMatchAfterTheLookup() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val arrivals = mutableListOf<Arrival>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { slow.arrivals.toList(arrivals) }
        // The bakery is linked, so it matched before any lookup; no position came for five minutes since.
        links.value = listOf(link(1, 10).copy(id = "node/1", name = "Bäckerei Korn", radiusMeters = 10).at(baeckerei))
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        val first = launch { slow.detect(arrival = false) }
        runCurrent()
        first.cancel()
        first.join()
        location.fix = null
        clock += 5 * MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)

        // In the market, "Not in a store"; its shops load slowly.
        slow.notInStore()
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        answer.complete(OverpassResult.Shops(listOf(marketShop)))
        detection.join()
        location.fix = Fix(52.5200, 13.40463, 5.0)
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = true)

        assertEquals(VisitSource.NOT_IN_STORE, slow.visit.value.source)
        assertTrue(arrivals.isEmpty())
    }

    private fun LinkedStore.at(point: GeoPoint) = copy(latitude = point.latitude, longitude = point.longitude)
}

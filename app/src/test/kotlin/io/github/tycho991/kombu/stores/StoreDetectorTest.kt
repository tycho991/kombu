package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.data.tasks.LinkedStore
import io.github.tycho991.kombu.data.tasks.StoreSettings
import io.github.tycho991.kombu.osmclient.Bounds
import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.GridCell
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
 * Tasks 4.1, 7.1, 7.2, 7.3 and 7.9 of store-detection: the specs "Position only while Kombu is open", "Finding the
 * store", "Limits of the lookup", "No positions are kept" and "The store of a visit", on fake positions, a fake shop
 * source and fake kept blocks.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreDetectorTest {
    private val settings = MutableStateFlow(
        StoreSettings(enabled = true, agreedHost = "overpass-api.de"),
    )
    private val links = MutableStateFlow<List<LinkedStore>>(emptyList())
    private val location = FakeLocation()
    private val shops = FakeShops()
    private var clock = 0L
    private val stored = FakeShopBlockStore()
    private val detector = StoreDetector(settings, links, location, shops, stored) { clock }

    // Two invented places about 300 m apart; the bakery is 40 m east of the market.
    private val markt = GeoPoint(52.5200, 13.4050)
    private val baeckerei = GeoPoint(52.5200, 13.40559)
    private val elsewhere = GeoPoint(52.5227, 13.4050)

    private fun link(listId: Long, at: Long, point: GeoPoint = markt) = LinkedStore(
        listId = listId,
        id = "way/456",
        name = "Markt am Platz",
        address = "Hauptstraße 1",
        latitude = point.latitude,
        longitude = point.longitude,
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

    // Position only while Kombu is open

    @Test
    fun nothingIsReadWhenOffWithoutAgreementOrWithoutPermission() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        settings.value = StoreSettings(enabled = false, agreedHost = "overpass-api.de")
        detector.detect(arrival = true)
        settings.value = StoreSettings(enabled = true, agreedHost = null)
        detector.detect(arrival = true)
        settings.value = StoreSettings(enabled = true, agreedHost = "overpass.example.org")
        detector.detect(arrival = true)
        settings.value = StoreSettings(enabled = true, agreedHost = "overpass-api.de")
        location.precise = false
        detector.detect(arrival = true)

        assertEquals(0, location.reads)
        assertEquals(0, shops.asked.size)
        assertEquals(Visit(), detector.visit.value)
    }

    @Test
    fun turningOffForgetsTheVisit() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals("Markt am Platz", detector.visit.value.store?.name)

        settings.value = settings.value.copy(enabled = false)
        later()

        assertEquals(Visit(), detector.visit.value)
        assertEquals(1, location.reads)
    }

    // Finding the store

    @Test
    fun aLinkedStoreIsFoundWithoutNetwork() = runTest {
        links.value = listOf(link(1, 10))
        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        // 30 m north of the center, with an accuracy of 20 m.
        location.fix = Fix(52.52027, 13.4050, 20.0)

        later()

        val visit = detector.visit.value
        assertEquals("way/456", visit.store?.id.toString())
        assertEquals(VisitSource.DETECTED, visit.source)
        assertTrue(visit.lookupFailed)
        assertEquals(30.0, checkNotNull(visit.store?.distanceMeters), 1.0)
    }

    @Test
    fun anOsmShopIsFoundAndTheNearestWins() = runTest {
        shops.result = OverpassResult.Shops(
            listOf(shop(1, "Bäckerei Korn", baeckerei), shop(2, "Getränke Eck", markt)),
        )
        location.fix = Fix(52.5200, 13.40530, 10.0)

        later()

        val visit = detector.visit.value
        assertEquals("Bäckerei Korn", visit.store?.name)
        assertEquals(
            listOf("Bäckerei Korn", "Getränke Eck"),
            visit.nearby.sortedBy { it.distanceMeters }.map { it.name },
        )
        assertFalse(visit.lookupFailed)
        assertEquals(1, shops.asked.size)
    }

    @Test
    fun aLinkedStoreHidesTheSameShopFromOpenStreetMap() = runTest {
        links.value = listOf(link(1, 10), link(2, 20))
        shops.result = OverpassResult.Shops(
            listOf(ShopCandidate(StoreId(ElementType.WAY, 456), "Markt", null, markt, 80)),
        )
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        later()

        val store = checkNotNull(detector.visit.value.store)
        assertEquals("Markt am Platz", store.name)
        assertEquals(listOf(1L, 2L), store.links.map { it.listId })
        assertEquals(1, detector.visit.value.nearby.size)
    }

    @Test
    fun anInaccuratePositionFindsNothing() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 150.0)

        detector.detect(arrival = true)

        assertNull(detector.visit.value.store)
    }

    @Test
    fun noPositionKeepsTheVisit() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()

        location.fix = null
        later()

        assertEquals("Markt am Platz", detector.visit.value.store?.name)
    }

    @Test
    fun aListOpenForFiveMinutesReadsAtMostFivePositions() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        detector.detect(arrival = true)

        // The list asks every ten seconds, more often than it does.
        repeat(29) {
            clock += 10_000
            detector.detect(arrival = false)
        }

        assertEquals(5, location.reads)
    }

    @Test
    fun aReturnToTheForegroundAlwaysReads() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        detector.detect(arrival = true)
        detector.detect(arrival = true)

        assertEquals(2, location.reads)
    }

    // Limits of the lookup

    @Test
    fun oneLookupPerBlockWhileKombuRuns() = runTest {
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei)))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        repeat(10) { later() }

        assertEquals(1, shops.asked.size)
        assertEquals(10, location.reads)
        assertEquals("https://overpass-api.de/api/interpreter", shops.asked.single().first)
    }

    @Test
    fun noLookupWithinFiveMinutesOfAFailure() = runTest {
        shops.result = OverpassResult.Failure(OverpassFailure.LIMITED)
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        detector.detect(arrival = true)
        clock += LOOKUP_BACKOFF_MILLIS - 1
        detector.detect(arrival = true)
        assertEquals(1, shops.asked.size)
        assertTrue(detector.visit.value.lookupFailed)

        shops.result = OverpassResult.Shops(emptyList())
        clock += 1
        detector.detect(arrival = true)

        assertEquals(2, shops.asked.size)
        assertFalse(detector.visit.value.lookupFailed)
    }

    @Test
    fun cachedBlocksAroundServeACellWhoseLookupFailed() = runTest {
        // The cells hold 0.01° of latitude: the first position is one cell south of the second, where the shop is.
        val south = GeoPoint(52.5150, 13.4050)
        val north = GeoPoint(52.5255, 13.4050)
        // The second shop lies in the block of the first cell only.
        val far = shop(2, "Fern", GeoPoint(52.5050, 13.4050))
        shops.result = OverpassResult.Shops(listOf(shop(1, "Getränke Eck", north), far))
        location.fix = Fix(south.latitude, south.longitude, 10.0)
        later()

        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        location.fix = Fix(north.latitude, north.longitude, 10.0)
        later()

        val visit = detector.visit.value
        assertEquals(2, shops.asked.size)
        assertTrue(visit.lookupFailed)
        assertEquals("Getränke Eck", visit.store?.name)
        assertEquals(listOf("Getränke Eck"), visit.nearby.map { it.name })
    }

    @Test
    fun anotherServerIsAskedAgainAndTheOldShopsAreForgotten() = runTest {
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", markt)))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals("Bäckerei Korn", detector.visit.value.store?.name)

        val own = "https://overpass.example.org/api/interpreter"
        settings.value = StoreSettings(enabled = true, endpoint = own, agreedHost = "overpass.example.org")
        shops.result = OverpassResult.Failure(OverpassFailure.SERVER)
        later()

        assertEquals(listOf("https://overpass-api.de/api/interpreter", own), shops.asked.map { it.first })
        assertNull(detector.visit.value.store)
        assertTrue(detector.visit.value.nearby.isEmpty())
    }

    @Test
    fun aKnownPlaceAfterARestartNeedsNoServer() = runTest {
        stored.blocks["https://overpass-api.de/api/interpreter" to GridCell.of(markt)] =
            listOf(shop(1, "Bäckerei Korn", markt))
        shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)

        detector.detect(arrival = true)

        assertEquals("Bäckerei Korn", detector.visit.value.store?.name)
        assertFalse(detector.visit.value.lookupFailed)
        assertTrue(shops.asked.isEmpty())
    }

    @Test
    fun everyAnswerIsKeptAndAFailureIsNot() = runTest {
        val far = GeoPoint(52.6000, 13.4050)
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", markt)))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        shops.result = OverpassResult.Failure(OverpassFailure.SERVER)
        location.fix = Fix(far.latitude, far.longitude, 10.0)
        later()

        val kept = "https://overpass-api.de/api/interpreter" to GridCell.of(markt)
        assertEquals(mapOf(kept to listOf(shop(1, "Bäckerei Korn", markt))), stored.blocks.toMap())
    }

    @Test
    fun turningOffDeletesTheKeptShops() = runTest {
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", markt)))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals(1, stored.blocks.size)

        detector.forget()
        assertTrue(stored.blocks.isEmpty())
        assertEquals(Visit(), detector.visit.value)

        // A detection while the switch is off deletes them too, in case the process ended before.
        stored.blocks["https://overpass-api.de/api/interpreter" to GridCell.of(markt)] = emptyList()
        settings.value = settings.value.copy(enabled = false)
        later()
        assertTrue(stored.blocks.isEmpty())
    }

    @Test
    fun aLinkedStoreIsDetectedWhileTheLookupStillRuns() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { slow.arrivals.toList(arrivals) }

        val detection = launch { slow.detect(arrival = true) }
        runCurrent()

        assertTrue(detection.isActive)
        assertEquals("Markt am Platz", slow.visit.value.store?.name)
        assertTrue(slow.visit.value.pending)
        // The list opens only once the shops are known: a nearer shop may still come.
        assertTrue(arrivals.isEmpty())

        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()

        assertEquals("Markt am Platz", slow.visit.value.store?.name)
        assertFalse(slow.visit.value.pending)
        assertEquals(listOf("Markt am Platz", "Bäckerei Korn"), slow.visit.value.nearby.map { it.name })
        assertEquals(1, arrivals.size)
    }

    @Test
    fun turningOffDuringALookupWaitsForNothingAndKeepsNothing() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        assertTrue(slow.visit.value.pending)

        slow.forget()

        assertTrue(detection.isActive)
        assertEquals(Visit(), slow.visit.value)
        assertEquals(1, stored.deletions)
        answer.complete(OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei))))
        detection.join()
        assertEquals(Visit(), slow.visit.value)
        assertTrue(stored.blocks.isEmpty())
    }

    @Test
    fun aDetectionWaitingForThePositionShowsNothingAfterTurningOff() = runTest {
        links.value = listOf(link(1, 10))
        var gate: CompletableDeferred<Unit>? = null
        val waiting = object : LocationSource {
            override val precise = true

            override suspend fun current(): Fix {
                gate?.await()
                return Fix(markt.latitude, markt.longitude, 10.0)
            }
        }
        val slow = StoreDetector(settings, links, waiting, shops, stored) { clock }
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { slow.arrivals.toList(arrivals) }
        // The block is in memory now, so the next update would show the market at once and open its list.
        slow.detect(arrival = true)
        assertEquals(1, arrivals.size)
        slow.notInStore()
        clock += MIN_READ_INTERVAL_MILLIS
        slow.detect(arrival = false)

        gate = CompletableDeferred()
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.forget()
        checkNotNull(gate).complete(Unit)
        detection.join()

        assertEquals(Visit(), slow.visit.value)
        assertEquals(1, arrivals.size)
    }

    @Test
    fun aDetectionWaitingForThePositionAsksNothingAfterTurningOff() = runTest {
        val gate = CompletableDeferred<Unit>()
        val waiting = object : LocationSource {
            override val precise = true

            override suspend fun current(): Fix {
                gate.await()
                return Fix(markt.latitude, markt.longitude, 10.0)
            }
        }
        val slow = StoreDetector(settings, links, waiting, shops, stored) { clock }

        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.forget()
        gate.complete(Unit)
        detection.join()

        assertTrue(shops.asked.isEmpty())
        assertTrue(stored.blocks.isEmpty())
        assertEquals(Visit(), slow.visit.value)
    }

    @Test
    fun aLookupThatDoesNotEndLeavesNoStoreAndTheNextDetectionReadsAgain() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val detection = launch { slow.detect(arrival = false) }
        runCurrent()
        assertTrue(slow.visit.value.pending)
        val visit = slow.visit.value.number

        detection.cancel()
        detection.join()

        // A nearer shop may still have come, so the market is no longer the store of the visit.
        assertFalse(slow.visit.value.pending)
        assertNull(slow.visit.value.store)
        val reads = location.reads
        answer.complete(OverpassResult.Shops(emptyList()))
        slow.detect(arrival = false)
        assertEquals(reads + 1, location.reads)
        assertEquals("Markt am Platz", slow.visit.value.store?.name)
        assertFalse(slow.visit.value.pending)
        assertEquals(visit, slow.visit.value.number)
    }

    @Test
    fun choosingTheMatchedStoreAfterACancelledLookupKeepsTheVisit() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val detection = launch { slow.detect(arrival = false) }
        runCurrent()
        val market = checkNotNull(slow.visit.value.store)
        val visit = slow.visit.value.number
        detection.cancel()
        detection.join()
        assertNull(slow.visit.value.store)

        slow.choose(market)

        assertEquals(visit, slow.visit.value.number)
        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)
        answer.complete(OverpassResult.Shops(emptyList()))
    }

    @Test
    fun choosingTheMatchedStoreAfterNotInAStoreStartsANewVisit() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        val market = checkNotNull(detector.visit.value.store)
        val visit = detector.visit.value.number

        detector.notInStore()
        detector.choose(market)

        assertNotEquals(visit, detector.visit.value.number)
    }

    @Test
    fun notInAStoreHoldsAfterACancelledLookup() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { slow.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        slow.notInStore()
        val visit = slow.visit.value.number

        detection.cancel()
        detection.join()
        answer.complete(OverpassResult.Shops(emptyList()))
        slow.detect(arrival = true)

        assertEquals(VisitSource.NOT_IN_STORE, slow.visit.value.source)
        assertNull(slow.visit.value.store)
        assertEquals(visit, slow.visit.value.number)
        assertTrue(arrivals.isEmpty())
    }

    @Test
    fun aChoiceDuringALookupIsNotPending() = runTest {
        val answer = CompletableDeferred<OverpassResult>()
        val slow = StoreDetector(settings, links, location, { _, _ -> answer.await() }, stored) { clock }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        val detection = launch { slow.detect(arrival = true) }
        runCurrent()
        val market = checkNotNull(slow.visit.value.store)
        assertTrue(slow.visit.value.pending)

        slow.choose(market)
        assertFalse(slow.visit.value.pending)

        answer.complete(OverpassResult.Shops(emptyList()))
        detection.join()
        assertFalse(slow.visit.value.pending)
        assertEquals(VisitSource.CHOSEN, slow.visit.value.source)
    }

    // The store of a visit

    @Test
    fun aChoiceHoldsUntilAnotherStoreIsMatched() = runTest {
        links.value = listOf(link(1, 10))
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei, radius = 10)))
        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        later()
        assertEquals("Bäckerei Korn", detector.visit.value.store?.name)

        val markt = detector.visit.value.nearby.first { it.name == "Markt am Platz" }
        detector.choose(markt)
        later()
        assertEquals("Markt am Platz", detector.visit.value.store?.name)
        assertEquals(VisitSource.CHOSEN, detector.visit.value.source)

        location.fix = Fix(this@StoreDetectorTest.markt.latitude, this@StoreDetectorTest.markt.longitude, 5.0)
        later()
        assertEquals(VisitSource.DETECTED, detector.visit.value.source)
    }

    @Test
    fun notInAStoreHoldsUntilNoStoreIsMatchedThenTheNextStoreShows() = runTest {
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()

        detector.notInStore()
        later()
        assertNull(detector.visit.value.store)
        assertEquals(VisitSource.NOT_IN_STORE, detector.visit.value.source)

        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 10.0)
        later()
        assertNull(detector.visit.value.source)

        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals("Markt am Platz", detector.visit.value.store?.name)
    }

    // Arrivals

    @Test
    fun anArrivalOnlyForALinkedStoreOncePerVisitAndOnlyOnStart() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        shops.result = OverpassResult.Shops(listOf(shop(1, "Bäckerei Korn", baeckerei, radius = 10)))
        links.value = listOf(link(1, 10), link(2, 20))

        location.fix = Fix(baeckerei.latitude, baeckerei.longitude, 5.0)
        detector.detect(arrival = true)
        assertTrue(arrivals.isEmpty())

        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        later()
        assertTrue(arrivals.isEmpty())

        detector.detect(arrival = true)
        detector.detect(arrival = true)
        assertEquals(1, arrivals.size)
        assertEquals("Markt am Platz", arrivals.single().store.name)
        assertEquals(listOf(1L, 2L), arrivals.single().lists)

        location.fix = Fix(elsewhere.latitude, elsewhere.longitude, 5.0)
        later()
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        detector.detect(arrival = true)
        assertEquals(2, arrivals.size)
    }

    @Test
    fun notInAStoreOpensNoList() = runTest {
        val arrivals = mutableListOf<Arrival>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.arrivals.toList(arrivals) }
        links.value = listOf(link(1, 10))
        location.fix = Fix(markt.latitude, markt.longitude, 5.0)
        later()
        detector.notInStore()

        detector.detect(arrival = true)

        assertNull(detector.visit.value.store)
        assertTrue(arrivals.isEmpty())
    }

    // Task 7.9: the findings of the review before v0.2.0-dev.31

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
    fun turningOnAgainReadsAPositionAtOnce() = runTest {
        location.fix = Fix(markt.latitude, markt.longitude, 10.0)
        later()
        assertEquals(1, location.reads)

        detector.forget()
        detector.detect(arrival = false)

        assertEquals(2, location.reads)
    }

    private class FakeLocation : LocationSource {
        override var precise = true
        var fix: Fix? = null
        var reads = 0

        override suspend fun current(): Fix? {
            reads++
            return fix
        }
    }

    private class FakeShops : ShopSource {
        var result: OverpassResult = OverpassResult.Shops(emptyList())
        val asked = mutableListOf<Pair<String, Bounds>>()

        override suspend fun shops(endpoint: String, bounds: Bounds): OverpassResult {
            asked += endpoint to bounds
            return result
        }
    }
}

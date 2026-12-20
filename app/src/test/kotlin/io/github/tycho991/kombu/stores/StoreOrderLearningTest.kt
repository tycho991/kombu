package io.github.tycho991.kombu.stores

import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.StoreAisle
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeAisles
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.StoreOrder
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Task 3.1 of store-order: learning from ticks in a linked store and the order that sorts the list, through
 * [StoreDetection] with a pretend position and invented shops (specs "Learning the order of a store", "No learning
 * without a linked store").
 */
@RunWith(RobolectricTestRunner::class)
class StoreOrderLearningTest {
    @get:Rule
    val apps = TestAppRule()

    private lateinit var app: TestApp
    private lateinit var wochen: LocalTaskList
    private var link = 0L

    private val markt = StoreMark("way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405)
    private val marktShop =
        ShopCandidate(StoreId(ElementType.WAY, 456), markt.name, markt.address, GeoPoint(52.52, 13.405), 60)
    private val korn = ShopCandidate(StoreId(ElementType.NODE, 1), "Bäckerei Korn", null, GeoPoint(52.52, 13.40559), 10)
    private val atMarkt = Fix(52.52, 13.405, 10.0)
    private val faraway = Fix(52.6, 13.5, 10.0)

    private fun start(linked: Boolean = true, writable: Boolean = true) {
        app = apps.create(withStores = true)
        runBlocking {
            app.storePreferences.agree("overpass-api.de")
            app.storePreferences.setEnabled(true)
            wochen = app.taskLists.choose(app.lists.add("wochen", "Wocheneinkauf", writable))
        }
        if (linked) link = insertLink(wochen)
        app.shops.result = OverpassResult.Shops(listOf(marktShop, korn))
        arrive(atMarkt)
    }

    private fun arrive(fix: Fix) = runBlocking {
        app.location.fix = fix
        app.stores.detector.detect(arrival = true)
    }

    private fun insertLink(list: LocalTaskList): Long = runBlocking {
        val clock = Clock.fixed(Instant.ofEpochMilli(app.now), ZoneOffset.UTC)
        val ics = VTodo.new("link-${list.localId}", markt.name, clock)
            .apply {
                recordStore(markt.id, markt.location, GeoPosition(markt.latitude, markt.longitude))
                isStoreLink = true
                storeRadius = 60
                complete()
            }.toIcs()
        checkNotNull(
            app.taskStore.insert(
                LocalTask(
                    listId = list.localId,
                    href = "${list.href}link.ics",
                    base = ics,
                    baseEtag = "\"1\"",
                    state = TaskState.SYNCED,
                ),
            ),
        ).localId
    }

    private fun tick(vararg categories: String, listId: Long = wochen.localId) = runBlocking {
        categories.forEach { app.stores.ticked(listId, it) }
    }

    private fun aisles(): Set<StoreAisle> = runBlocking {
        checkNotNull(app.tasks.task(link)?.shown?.let { VTodo.parse(it) }).storeAisles.toSet()
    }

    private fun state(): TaskState? = runBlocking { app.tasks.task(link)?.state }

    @Test
    fun aVisitInALinkedStore() {
        start()

        tick("Obst & Gemüse", "Obst & Gemüse", "Kühlregal", "Tiefkühl")

        assertEquals(
            setOf(StoreAisle("Obst & Gemüse", 1, 0), StoreAisle("Kühlregal", 1, 1), StoreAisle("Tiefkühl", 1, 2)),
            aisles(),
        )
        assertEquals(TaskState.CHANGED, state())
    }

    @Test
    fun aTickWhileTheShopsAroundStillLoadRecordsNothing() {
        app = apps.create(withStores = true)
        runBlocking {
            app.storePreferences.agree("overpass-api.de")
            app.storePreferences.setEnabled(true)
            wochen = app.taskLists.choose(app.lists.add("wochen", "Wocheneinkauf"))
        }
        link = insertLink(wochen)
        val gate = CompletableDeferred<Unit>()
        app.shops.gate = gate
        app.shops.result = OverpassResult.Shops(listOf(marktShop, korn))
        app.location.fix = atMarkt
        val detection = Thread { runBlocking { app.stores.detector.detect(arrival = true) } }.apply { start() }
        val deadline = System.currentTimeMillis() + 5_000
        while (!app.stores.detector.visit.value.pending) {
            check(System.currentTimeMillis() < deadline) { "The lookup did not start" }
            Thread.sleep(10)
        }

        // The market shows, but a nearer shop may still come: a tick records no store and teaches nothing.
        assertEquals("Markt am Platz", app.stores.detector.visit.value.store?.name)
        assertNull(runBlocking { app.stores.currentStore() })
        tick("Kühlregal")
        assertEquals(emptySet<StoreAisle>(), aisles())

        gate.complete(Unit)
        detection.join()
        assertEquals(markt.id, runBlocking { app.stores.currentStore() }?.id)
        tick("Tiefkühl")
        assertEquals(setOf(StoreAisle("Tiefkühl", 1, 0)), aisles())
    }

    /** Task 7.9 of store-detection: a store that a tick would not record does not sort the list either. */
    @Test
    fun theListIsNotSortedWhileTheShopsAroundStillLoad() {
        start()
        tick("Obst & Gemüse", "Kühlregal")
        val order = SortingStore("Markt am Platz", StoreOrder(mapOf("Obst & Gemüse" to 0.0, "Kühlregal" to 1.0)))
        assertEquals(order, runBlocking { app.stores.sorting(wochen.localId).first() })
        // Forgotten shops must be loaded again, now slowly.
        runBlocking { app.stores.detector.forget() }
        val gate = CompletableDeferred<Unit>()
        app.shops.gate = gate
        val detection = Thread { arrive(atMarkt) }.apply { start() }
        val deadline = System.currentTimeMillis() + 5_000
        while (!app.stores.detector.visit.value.pending) {
            check(System.currentTimeMillis() < deadline) { "The lookup did not start" }
            Thread.sleep(10)
        }

        assertEquals("Markt am Platz", app.stores.detector.visit.value.store?.name)
        assertNull(runBlocking { app.stores.sorting(wochen.localId).first() })

        gate.complete(Unit)
        detection.join()
        assertEquals(order, runBlocking { app.stores.sorting(wochen.localId).first() })
    }

    @Test
    fun aNewVisitStartsAtPlaceZero() {
        start()
        tick("Obst & Gemüse", "Kühlregal")

        arrive(faraway)
        arrive(atMarkt)
        tick("Kühlregal")

        assertEquals(setOf(StoreAisle("Obst & Gemüse", 1, 0), StoreAisle("Kühlregal", 2, 1)), aisles())
    }

    @Test
    fun choosingAnotherStoreStartsANewVisit() {
        start()
        val detector = app.stores.detector
        val first = detector.visit.value.number
        val nearby = detector.visit.value.nearby

        detector.choose(nearby.first { it.id == marktShop.id })
        assertEquals(first, detector.visit.value.number)
        detector.choose(nearby.first { it.id == korn.id })
        assertNotEquals(first, detector.visit.value.number)
    }

    @Test
    fun aStoreNotLinkedToTheListLearnsNothing() {
        start(linked = false)
        val other = runBlocking { app.taskLists.choose(app.lists.add("markt", "Markt", true)) }
        link = insertLink(other)

        tick("Kühlregal")

        assertEquals(TaskState.SYNCED, state())
        assertEquals(emptySet<StoreAisle>(), aisles())
    }

    @Test
    fun notInAStoreLearnsNothing() {
        start()
        app.stores.detector.notInStore()

        tick("Kühlregal")

        assertEquals(TaskState.SYNCED, state())
    }

    @Test
    fun aReadOnlyListLearnsNothing() {
        start(writable = false)

        tick("Kühlregal")

        assertEquals(TaskState.SYNCED, state())
    }

    @Test
    fun detectionOffLearnsNothingAndDoesNotSort() {
        start()
        tick("Obst & Gemüse", "Kühlregal")
        runBlocking { app.storePreferences.setEnabled(false) }

        tick("Tiefkühl")

        assertEquals(2, aisles().size)
        assertNull(runBlocking { app.stores.sorting(wochen.localId).first() })
        assertNull(runBlocking { app.stores.currentStore() })
    }

    @Test
    fun theOrderSortsOnlyTheLinkedListWhileInTheStore() {
        start()
        tick("Obst & Gemüse", "Kühlregal")
        val other = runBlocking { app.taskLists.choose(app.lists.add("markt", "Markt", true)) }

        assertEquals(
            SortingStore("Markt am Platz", StoreOrder(mapOf("Obst & Gemüse" to 0.0, "Kühlregal" to 1.0))),
            runBlocking { app.stores.sorting(wochen.localId).first() },
        )
        assertNull(runBlocking { app.stores.sorting(other.localId).first() })

        app.stores.detector.notInStore()
        assertNull(runBlocking { app.stores.sorting(wochen.localId).first() })
    }

    @Test
    fun withoutDetectionThereIsNoStoreNoLearningAndNoOrder() = runBlocking {
        StoreOrderSource.None.ticked(1, "Kühlregal")
        assertNull(StoreOrderSource.None.currentStore())
        assertNull(StoreOrderSource.None.sorting(1).first())
    }
}

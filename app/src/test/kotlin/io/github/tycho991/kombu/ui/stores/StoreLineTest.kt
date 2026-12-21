package io.github.tycho991.kombu.ui.stores

import android.Manifest
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.caldavclient.GeoPosition
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeId
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.OverpassFailure
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import io.github.tycho991.kombu.stores.Fix
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Tasks 5.2 and 5.3 of store-detection: the hint, the store line and the store sheet in the shopping list, with a
 * pretend position, invented shops and a pretend Overpass server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class StoreLineTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var app: TestApp
    private lateinit var wochen: LocalTaskList
    private var milch = 0L

    // Invented places: the market, a bakery 40 m east and a drinks shop 80 m west of it.
    private val markt = StoreMark("way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405)
    private val atMarkt = Fix(52.52, 13.405, 10.0)
    private val korn = ShopCandidate(StoreId(ElementType.NODE, 1), "Bäckerei Korn", null, GeoPoint(52.52, 13.40559), 10)
    private val eck = ShopCandidate(StoreId(ElementType.NODE, 2), "Getränke Eck", null, GeoPoint(52.52, 13.40382), 10)
    private val marktShop = ShopCandidate(
        StoreId(ElementType.WAY, 456),
        "Markt am Platz",
        "Hauptstraße 1",
        GeoPoint(52.52, 13.405),
        60,
    )

    private val lifecycle = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun start(on: Boolean = true, writable: Boolean = true, prepare: TestApp.() -> Unit = {}) {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        app = apps.create(withStores = true)
        runBlocking {
            app.shopping.setLastArea(Area.SHOPPING)
            if (on) {
                app.storePreferences.agree("overpass-api.de")
                app.storePreferences.setEnabled(true)
            }
            wochen = app.taskLists.choose(app.lists.add("wochen", "Wocheneinkauf", writable))
            app.shopping.setLastListId(wochen.localId)
        }
        milch = item(wochen, "Milch")
        app.prepare()
        val ask = AskLocation { onDone -> onDone() }
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycle, LocalAskLocation provides ask) {
                KombuTheme { KombuApp(app.dependencies) }
            }
        }
        waitFor("Milch")
    }

    private fun item(list: LocalTaskList, summary: String): Long = runBlocking {
        val uid = summary.lowercase()
        val ics = VTodo.new(uid, summary, Clock.fixed(Instant.ofEpochMilli(app.now), ZoneOffset.UTC)).toIcs()
        checkNotNull(
            app.taskStore.insert(
                LocalTask(
                    listId = list.localId,
                    href = "${list.href}$uid.ics",
                    base = ics,
                    baseEtag = "\"1\"",
                    state = TaskState.SYNCED,
                ),
            ),
        ).localId
    }

    private fun shown(text: String, substring: Boolean = false): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(text: String, substring: Boolean = false) =
        composeRule.waitUntil(5_000) { shown(text, substring) }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(5_000) {
        composeRule.waitForIdle()
        condition()
    }

    private fun top(text: String): Float =
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().first().positionInRoot.y

    private fun storeOf(localId: Long): String? =
        runBlocking { app.tasks.task(localId) }?.shown?.let { VTodo.parse(it)?.storeId }

    private fun tick(name: String) {
        composeRule.onNode(isToggleable() and hasParent(hasText(name))).performClick()
        composeRule.waitForIdle()
    }

    private fun links() = runBlocking { app.storeLinks.linkedStores().first() }

    // Hint in the shopping list

    @Test
    fun theHintShowsWhileDetectionIsOffAndUnanswered() {
        start(on = false)

        waitFor("Kombu can detect the store", substring = true)
        assertTrue(shown("Turn on"))
        assertTrue(shown("No thanks"))
        assertFalse(shown("Choose store"))
    }

    @Test
    fun noThanksHidesTheHintForGood() {
        start(on = false)
        waitFor("No thanks")

        composeRule.onNodeWithText("No thanks").performClick()

        waitUntil { !shown("Kombu can detect the store", substring = true) }
        val settings = runBlocking { app.storePreferences.settings.first() }
        assertTrue(settings.hintAnswered)
        assertFalse(settings.enabled)
    }

    @Test
    fun turnOnAsksForTheAgreementAndShowsTheLine() {
        start(on = false)
        waitFor("Turn on")

        composeRule.onNodeWithText("Turn on").performClick()
        waitFor("overpass-api.de", substring = true)
        composeRule.onNodeWithText("Agree").performClick()

        waitFor("Choose store")
        assertTrue(runBlocking { app.storePreferences.settings.first() }.enabled)
        assertFalse(shown("Kombu can detect the store", substring = true))
    }

    // The store in the shopping list

    @Test
    fun theDetectedStoreIsShownWithItsAddress() {
        start {
            shops.result = OverpassResult.Shops(listOf(marktShop))
            location.fix = atMarkt
        }

        waitFor("Markt am Platz")
        assertTrue(shown("Hauptstraße 1"))
        assertFalse(composeRule.onAllNodes(hasContentDescription("Linked to this list")).fetchSemanticsNodes().any())
    }

    @Test
    fun withoutAStoreTheLineOffersToChooseOne() {
        start()

        waitFor("Choose store")
    }

    @Test
    fun withDetectionOffThereIsNoLine() {
        start(on = false) { runBlocking { storePreferences.answerHint() } }

        assertFalse(shown("Choose store"))
        assertFalse(shown("Kombu can detect the store", substring = true))
        assertEquals(0, app.location.reads)
    }

    /** Task 7.9: a new server left without an answer asks again in the shopping list, and reads no position. */
    @Test
    fun anUnansweredNewServerIsAskedForInTheList() {
        start {
            runBlocking { storePreferences.setEndpoint("https://overpass.example.org/api/interpreter") }
        }

        waitFor("server overpass.example.org", substring = true)
        assertEquals(0, app.location.reads)
        composeRule.onNodeWithText("Agree").performClick()

        waitUntil { runBlocking { app.storePreferences.settings.first() }.agreed }
        assertFalse(shown("server overpass.example.org", substring = true))
    }

    /** Lets [minutes] pass in steps of ten seconds, on the app's clock and the screen's. */
    private fun pass(minutes: Int) = repeat(minutes * 6) {
        app.now += 10_000
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.waitForIdle()
        // The detection reads the settings on another thread before it waits for the next minute.
        Thread.sleep(20)
        composeRule.waitForIdle()
    }

    @Test
    fun theListReadsAtMostOncePerMinuteAndNothingWhileStopped() {
        start {
            shops.result = OverpassResult.Shops(listOf(marktShop))
            location.fix = atMarkt
        }
        waitFor("Markt am Platz")

        pass(minutes = 4)
        val open = app.location.reads
        assertTrue("$open reads", open in 2..5)

        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.CREATED }
        composeRule.waitForIdle()
        val stopped = app.location.reads
        pass(minutes = 3)
        assertEquals(stopped, app.location.reads)
    }

    // The store sheet

    @Test
    fun theSheetListsLinkedStoresFirstThenByDistanceWithTheAttribution() {
        start {
            runBlocking { storeLinks.link(wochen.localId, markt, 60) }
            shops.result = OverpassResult.Shops(listOf(eck, korn))
            // 10 m east of the market's center: the bakery is 30 m away, the drinks shop 90 m.
            location.fix = Fix(52.52, 13.40515, 5.0)
        }
        waitFor("Markt am Platz")

        composeRule.onNodeWithText("Markt am Platz").performClick()
        waitFor("Bäckerei Korn")

        assertTrue(top("Bäckerei Korn") > top("Hauptstraße 1 · 10 m"))
        assertTrue(top("Getränke Eck") > top("Bäckerei Korn"))
        assertTrue(shown("30 m"))
        assertTrue(shown("© OpenStreetMap contributors"))
    }

    @Test
    fun aChosenStoreIsShownAndRecordedOnTicks() {
        start {
            shops.result = OverpassResult.Shops(listOf(korn, marktShop))
            location.fix = Fix(52.52, 13.40559, 5.0)
        }
        waitFor("Bäckerei Korn")

        composeRule.onNodeWithText("Bäckerei Korn").performClick()
        waitFor("Markt am Platz")
        composeRule.onNodeWithText("Markt am Platz").performClick()
        waitUntil { !shown("Not in a store") }
        assertTrue(shown("Markt am Platz"))

        tick("Milch")
        waitUntil { storeOf(milch) == "way/456" }
    }

    @Test
    fun notInAStoreRecordsNoStore() {
        start {
            shops.result = OverpassResult.Shops(listOf(marktShop))
            location.fix = atMarkt
        }
        waitFor("Markt am Platz")

        composeRule.onNodeWithText("Markt am Platz").performClick()
        waitFor("Not in a store")
        composeRule.onNodeWithText("Not in a store").performClick()

        waitFor("Choose store")
        tick("Milch")
        waitUntil { runBlocking { app.tasks.task(milch) }?.state == TaskState.CHANGED }
        assertNull(storeOf(milch))
    }

    @Test
    fun linkingAndUnlinkingTheStoreOfTheVisit() {
        start {
            shops.result = OverpassResult.Shops(listOf(marktShop))
            location.fix = atMarkt
        }
        waitFor("Markt am Platz")
        composeRule.onNodeWithText("Markt am Platz").performClick()
        waitFor("Link to Wocheneinkauf")

        composeRule.onNodeWithText("Link to Wocheneinkauf").performClick()

        waitFor("Remove link to Wocheneinkauf")
        assertEquals(listOf("way/456"), links().map { it.id })
        assertEquals(60, links().single().radiusMeters)
        assertTrue(app.sync.calls.contains("afterLocalChange"))

        composeRule.onNodeWithText("Remove link to Wocheneinkauf").performClick()

        waitFor("Link to Wocheneinkauf")
        assertTrue(links().isEmpty())
    }

    @Test
    fun aReadOnlyListShowsTheLinkWithoutActions() {
        start(writable = false) {
            runBlocking {
                taskStore.insert(
                    LocalTask(
                        listId = wochen.localId,
                        href = "${wochen.href}link.ics",
                        base = VTodo.new("link", "Markt am Platz", Clock.systemUTC()).apply {
                            recordStore(markt.id, markt.location, GeoPosition(markt.latitude, markt.longitude))
                            isStoreLink = true
                            storeRadius = 60
                            complete()
                        }.toIcs(),
                        baseEtag = "\"1\"",
                        state = TaskState.SYNCED,
                    ),
                )
            }
            location.fix = atMarkt
        }
        waitFor("Markt am Platz")
        composeRule.onNodeWithText("Markt am Platz").performClick()

        waitFor("Linked to Wocheneinkauf")
        assertFalse(shown("Remove link to Wocheneinkauf"))
        assertFalse(shown("Link to Wocheneinkauf"))
    }

    @Test
    fun aFailedLookupIsSaidAndLinkedStoresAreStillFound() {
        start {
            runBlocking { storeLinks.link(wochen.localId, markt, 60) }
            shops.result = OverpassResult.Failure(OverpassFailure.NETWORK)
            location.fix = atMarkt
        }
        waitFor("Markt am Platz")

        composeRule.onNodeWithText("Markt am Platz").performClick()

        waitFor("Shops nearby could not be loaded.")
    }
}

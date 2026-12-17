package io.github.tycho991.kombu.ui.stores

import android.Manifest
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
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
import io.github.tycho991.kombu.caldavclient.StoreAisle
import io.github.tycho991.kombu.caldavclient.TaskStatus
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.caldavclient.addToAisle
import io.github.tycho991.kombu.caldavclient.isStoreLink
import io.github.tycho991.kombu.caldavclient.recordStore
import io.github.tycho991.kombu.caldavclient.storeAisles
import io.github.tycho991.kombu.caldavclient.storeRadius
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.osmclient.ElementType
import io.github.tycho991.kombu.osmclient.GeoPoint
import io.github.tycho991.kombu.osmclient.OverpassResult
import io.github.tycho991.kombu.osmclient.ShopCandidate
import io.github.tycho991.kombu.osmclient.StoreId
import io.github.tycho991.kombu.stores.Fix
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Task 3.2 of store-order: the shopping list sorted by the learned order of the linked store of the visit, the line
 * that says so, and learning through ticks on the screen, with a pretend position and invented shops.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h1400dp")
class StoreOrderLineTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var app: TestApp
    private lateinit var wochen: LocalTaskList
    private var link = 0L
    private var kaese = 0L

    private val marktShop =
        ShopCandidate(StoreId(ElementType.WAY, 456), "Markt am Platz", "Hauptstraße 1", GeoPoint(52.52, 13.405), 60)
    private val atMarkt = Fix(52.52, 13.405, 10.0)

    /** The learned order of the spec's example: average places 0, 1.5 and 3. */
    private val example = listOf("Tiefkühl" to 0, "Obst & Gemüse" to 1, "Obst & Gemüse" to 2, "Kühlregal" to 3)

    private val lifecycle = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun clock() = Clock.fixed(Instant.ofEpochMilli(app.now), ZoneOffset.UTC)

    private fun start(learned: List<Pair<String, Int>> = example, linkTo: String = "wochen") {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        app = apps.create(withStores = true)
        runBlocking {
            app.shopping.setLastArea(Area.SHOPPING)
            app.storePreferences.agree("overpass-api.de")
            app.storePreferences.setEnabled(true)
            wochen = app.taskLists.choose(app.lists.add("wochen", "Wocheneinkauf", true))
            val linked = if (linkTo == "wochen") wochen else app.taskLists.choose(app.lists.add(linkTo, linkTo, true))
            link = insert(linked, "link", linkIcs(learned))
            app.shopping.setLastListId(wochen.localId)
        }
        kaese = item("Käse", "Kühlregal")
        item("Äpfel", "Obst & Gemüse")
        item("Erbsen", "Tiefkühl")
        item("Brot", "Bäcker")
        item("Batterien", null)
        app.shops.result = OverpassResult.Shops(listOf(marktShop))
        app.location.fix = atMarkt
        val ask = AskLocation { onDone -> onDone() }
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycle, LocalAskLocation provides ask) {
                KombuTheme { KombuApp(app.dependencies) }
            }
        }
        waitFor("Markt am Platz")
    }

    private fun linkIcs(learned: List<Pair<String, Int>>): String = VTodo.new("link", "Markt am Platz", clock()).apply {
        recordStore("way/456", "Markt am Platz, Hauptstraße 1", GeoPosition(52.52, 13.405))
        isStoreLink = true
        storeRadius = 60
        complete()
        learned.forEach { (category, place) -> addToAisle(category, place) }
    }.toIcs()

    private suspend fun insert(list: LocalTaskList, uid: String, ics: String): Long = checkNotNull(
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

    private fun item(summary: String, category: String?) = runBlocking {
        val todo = VTodo.new(summary.lowercase(), summary, clock()).apply { categories = listOfNotNull(category) }
        insert(wochen, summary.lowercase(), todo.toIcs())
    }

    private fun shown(text: String): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) { shown(text) }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(5_000) {
        composeRule.waitForIdle()
        condition()
    }

    private fun top(text: String): Float? =
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y

    /** Whether all [names] are shown, from top to bottom in this order. */
    private fun inOrder(vararg names: String): Boolean {
        val tops = names.map(::top)
        return tops.all { it != null } && tops.filterNotNull().zipWithNext().all { (a, b) -> a < b }
    }

    private fun tick(name: String) {
        composeRule.onNode(isToggleable() and hasParent(hasText(name))).performClick()
        composeRule.waitForIdle()
    }

    private fun status(localId: Long): TaskStatus? =
        runBlocking { app.tasks.task(localId) }?.shown?.let { VTodo.parse(it) }?.status

    private fun aisles(): Set<StoreAisle> =
        runBlocking { app.tasks.task(link) }?.shown?.let { VTodo.parse(it) }?.storeAisles.orEmpty().toSet()

    @Test
    fun theListIsSortedForTheStoreAndSaysSo() {
        start()

        waitFor("Sorted for this store")
        waitUntil { inOrder("Erbsen", "Äpfel", "Käse", "Brot", "Batterien") }
    }

    @Test
    fun leavingTheStoreReturnsToTheUsualOrder() {
        start()
        waitFor("Sorted for this store")

        composeRule.onNodeWithText("Markt am Platz").performClick()
        waitFor("Not in a store")
        composeRule.onNodeWithText("Not in a store").performClick()

        waitFor("Choose store")
        assertFalse(shown("Sorted for this store"))
        waitUntil { inOrder("Äpfel", "Käse", "Erbsen", "Batterien") }
    }

    @Test
    fun tooLittleLearnedKeepsTheUsualOrder() {
        start(learned = listOf("Kühlregal" to 0))

        waitUntil { inOrder("Äpfel", "Käse", "Erbsen", "Batterien") }
        assertFalse(shown("Sorted for this store"))
    }

    @Test
    fun anotherListKeepsTheUsualOrder() {
        start(linkTo = "Markt")
        // Arriving in the store opened the linked list; the user goes back to the other one.
        waitFor("Markt")
        runBlocking { app.shopping.setLastListId(wochen.localId) }

        waitUntil { inOrder("Äpfel", "Käse", "Erbsen", "Batterien") }
        assertFalse(shown("Sorted for this store"))
    }

    @Test
    fun ticksOnTheScreenTeachTheOrder() {
        start(learned = emptyList())

        tick("Batterien")
        tick("Käse")
        waitUntil { aisles() == setOf(StoreAisle("Kühlregal", 1, 0)) }
        tick("Käse")
        waitUntil { status(kaese) == TaskStatus.NEEDS_ACTION }
        tick("Käse")
        tick("Äpfel")

        waitUntil { aisles() == setOf(StoreAisle("Kühlregal", 1, 0), StoreAisle("Obst & Gemüse", 1, 1)) }
        assertEquals(TaskState.CHANGED, runBlocking { app.tasks.task(link) }?.state)
    }
}

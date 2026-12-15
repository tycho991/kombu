package io.github.tycho991.kombu.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.caldavclient.VTodo
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.ChoreListResult
import io.github.tycho991.kombu.data.tasks.LocalTask
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.StoreMark
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.stores.Fix
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Task 4.2 of store-detection: the specs "Opening the list of a linked store", "Opening only on a quiet screen" and
 * "Which list opens", with a pretend position and invented stores.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class StoreArrivalTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var app: TestApp
    private val markt = StoreMark("way/456", "Markt am Platz", "Hauptstraße 1", 52.52, 13.405)
    private val atMarkt = Fix(52.52, 13.405, 10.0)

    private fun start(area: Area, link: AppLink? = null, prepare: TestApp.() -> Unit) {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        app = apps.create(withStores = true)
        runBlocking {
            app.shopping.setLastArea(area)
            app.storePreferences.agree("overpass-api.de")
            app.storePreferences.setEnabled(true)
        }
        app.prepare()
        composeRule.setContent { KombuTheme { KombuApp(app.dependencies, link = link) } }
        composeRule.waitForIdle()
    }

    private fun TestApp.list(path: String, name: String): LocalTaskList =
        runBlocking { taskLists.choose(lists.add(path, name)) }

    private fun TestApp.link(list: LocalTaskList) {
        runBlocking { storeLinks.link(list.localId, markt, 60) }
        now += 1_000
    }

    private fun TestApp.open(list: LocalTaskList) = runBlocking { shopping.setLastListId(list.localId) }

    private fun TestApp.item(list: LocalTaskList, summary: String) = runBlocking {
        val uid = summary.lowercase()
        val ics = VTodo.new(uid, summary, Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)).toIcs()
        taskStore.insert(
            LocalTask(
                listId = list.localId,
                href = "${list.href}$uid.ics",
                base = ics,
                baseEtag = "\"1\"",
                state = TaskState.SYNCED,
            ),
        )
    }

    /** Kombu comes back to the foreground in the store. */
    private fun comeBack() {
        app.location.fix = atMarkt
        runBlocking { app.stores.detector.detect(arrival = true) }
        composeRule.waitForIdle()
    }

    private fun shown(text: String): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) { shown(text) }

    private fun openListId(): Long? = runBlocking { app.shopping.lastListId.first() }

    private fun barItem(label: String) = composeRule.onNode(hasText(label) and isSelectable())

    // Opening the list of a linked store

    @Test
    fun arrivingOnTheRecipeListOpensTheLinkedList() {
        lateinit var wochen: LocalTaskList
        start(Area.RECIPES) {
            wochen = list("wochen", "Wocheneinkauf")
            open(list("drogerie", "Drogerie"))
            link(wochen)
            location.fix = atMarkt
        }

        waitFor("Wocheneinkauf opened for Markt am Platz")
        barItem("Shopping").assertIsSelected()
        assertEquals(wochen.localId, openListId())
        assertEquals(Area.SHOPPING, runBlocking { app.shopping.lastArea.first() })
    }

    @Test
    fun onlyOncePerVisit() {
        start(Area.RECIPES) {
            link(list("wochen", "Wocheneinkauf"))
            location.fix = atMarkt
        }
        waitFor("Wocheneinkauf opened for Markt am Platz")
        barItem("Recipes").performClick()
        waitFor("Search recipes")

        comeBack()

        barItem("Recipes").assertIsSelected()
    }

    @Test
    fun noListOpensWhileKombuStaysInTheForeground() {
        start(Area.RECIPES) { link(list("wochen", "Wocheneinkauf")) }
        waitFor("Search recipes")

        app.location.fix = atMarkt
        app.now += 60_000
        runBlocking { app.stores.detector.detect(arrival = false) }

        barItem("Recipes").assertIsSelected()
        assertEquals("Markt am Platz", app.stores.detector.visit.value.store?.name)
    }

    @Test
    fun anOpenEditorStays() {
        start(Area.RECIPES, link = AppLink.Import("Gemüsebrühe\nZUTATEN\n• 1000 g Wasser\nSCHRITTE\n1. Aufkochen.")) {
            link(list("wochen", "Wocheneinkauf"))
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasSetTextAction() and hasText("Gemüsebrühe")).fetchSemanticsNodes().isNotEmpty()
        }

        comeBack()

        assertTrue(composeRule.onAllNodes(hasSetTextAction() and hasText("Gemüsebrühe")).fetchSemanticsNodes().any())
        assertTrue(!shown("Wocheneinkauf opened for Markt am Platz"))
    }

    // Opening only on a quiet screen

    @Test
    fun openItemDetailsStay() {
        lateinit var drogerie: LocalTaskList
        start(Area.SHOPPING) {
            link(list("wochen", "Wocheneinkauf"))
            drogerie = list("drogerie", "Drogerie")
            open(drogerie)
            item(drogerie, "Milch")
        }
        waitFor("Milch")
        composeRule.onNodeWithText("Milch").performClick()
        waitFor("Quantity")

        comeBack()

        assertTrue(shown("Quantity"))
        assertEquals(drogerie.localId, openListId())
        assertTrue(app.dependencies.busy.busy)
    }

    @Test
    fun anOpenChoreSheetStays() {
        start(Area.HOUSEHOLD) {
            link(list("wochen", "Wocheneinkauf"))
            runBlocking { choreLists.choose(lists.add("haushalt", "Haushalt")) as ChoreListResult.Chosen }
        }
        waitFor("Choose rooms")
        composeRule.onNode(hasSetTextAction()).performTextInput("Water the plants")
        composeRule.onNode(hasContentDescription("Add chore")).performClick()
        waitFor("New chore")

        comeBack()

        assertTrue(shown("New chore"))
        assertEquals(Area.HOUSEHOLD, runBlocking { app.shopping.lastArea.first() })
    }

    @Test
    fun aClosedSheetNoLongerCounts() {
        start(Area.SHOPPING) {
            val drogerie = list("drogerie", "Drogerie")
            open(drogerie)
            item(drogerie, "Milch")
        }
        waitFor("Milch")
        composeRule.onNodeWithText("Milch").performClick()
        waitFor("Quantity")
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        composeRule.waitUntil(5_000) { !shown("Quantity") }

        assertTrue(!app.dependencies.busy.busy)
    }

    // Which list opens

    @Test
    fun theListLinkedLastOpensWhenTheOpenListIsNotLinked() {
        lateinit var party: LocalTaskList
        start(Area.RECIPES) {
            link(list("wochen", "Wocheneinkauf"))
            party = list("party", "Party")
            link(party)
            open(list("drogerie", "Drogerie"))
            location.fix = atMarkt
        }

        waitFor("Party opened for Markt am Platz")
        assertEquals(party.localId, openListId())
    }

    @Test
    fun theOpenListOpensWhenItIsLinked() {
        lateinit var wochen: LocalTaskList
        start(Area.RECIPES) {
            wochen = list("wochen", "Wocheneinkauf")
            link(wochen)
            link(list("party", "Party"))
            open(wochen)
            location.fix = atMarkt
        }

        waitFor("Wocheneinkauf opened for Markt am Platz")
        assertEquals(wochen.localId, openListId())
    }
}

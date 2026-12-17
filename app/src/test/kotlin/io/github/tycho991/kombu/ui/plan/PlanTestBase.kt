package io.github.tycho991.kombu.ui.plan

import android.content.Context
import android.provider.Settings
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.caldavclient.VEvent
import io.github.tycho991.kombu.data.meals.ChooseResult
import io.github.tycho991.kombu.data.meals.LocalMeal
import io.github.tycho991.kombu.data.meals.PlanCalendar
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.robolectric.shadows.ShadowLooper
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The app opened on the plan area with an in-memory database and a pretend calendar server. The device stands on
 * Wednesday 2026-12-02, 10:00 in Berlin.
 */
abstract class PlanTestBase {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    protected lateinit var app: TestApp

    /** A link from outside the app, as the activity hands it on; the app clears it once handled. */
    protected var outsideLink: AppLink? by mutableStateOf(null)
    private var back: OnBackPressedDispatcher? = null
    protected val berlin: ZoneId = ZoneId.of("Europe/Berlin")
    protected val wednesday: LocalDate = LocalDate.of(2026, 12, 2)

    protected fun start(area: Area = Area.PLAN, prepare: TestApp.() -> Unit = {}) {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        app = apps.create()
        app.zone = berlin
        app.now = Instant.parse("2026-12-02T09:00:00Z").toEpochMilli()
        runBlocking { app.shopping.setLastArea(area) }
        app.prepare()
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(app.dependencies, link = outsideLink, onLinkHandled = { outsideLink = null }) }
        }
        composeRule.waitForIdle()
    }

    /** A synced recipe [name] for [servings], or without servings, with the Cookbook id `r<name>`. */
    protected fun TestApp.recipe(name: String, servings: Int? = null, ingredient: String = "1 Zwiebel"): Long {
        val yield = servings?.let { ""","recipeYield":$it""" }.orEmpty()
        return insert(
            """{"name":"$name"$yield,"recipeIngredient":["$ingredient"],"recipeInstructions":["Kochen."]}""",
            remoteId = "r$name",
        ).localId
    }

    /** A calendar on the server, chosen as the plan on the device. */
    protected fun TestApp.plan(
        name: String = "Essensplan",
        owned: Boolean = true,
        writable: Boolean = true,
        description: String? = null,
    ): PlanCalendar = runBlocking {
        val remote: EventCalendar = calendars.add(name.lowercase(), name, owned, writable, description)
        (planCalendars.choose(remote) as ChooseResult.Chosen).calendar
    }

    /** A synced event [summary] from [start] to [end] (Berlin times), as a sync downloads it. */
    protected fun TestApp.event(
        calendar: PlanCalendar,
        uid: String,
        summary: String,
        start: String,
        end: String,
        change: VEvent.() -> Unit = {},
    ): LocalMeal = runBlocking {
        val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
        val event = VEvent.create(uid, summary, at(start), at(end), clock).apply(change)
        synced(calendar, uid, event.toIcs())
    }

    /** A synced event with the iCalendar text [ics], as another app wrote it. */
    protected fun TestApp.synced(calendar: PlanCalendar, uid: String, ics: String): LocalMeal = runBlocking {
        checkNotNull(
            mealStore.insert(
                LocalMeal(
                    calendarId = calendar.localId,
                    href = "${calendar.href}$uid.ics",
                    base = ics,
                    baseEtag = "\"1\"",
                    state = TaskState.SYNCED,
                ),
            ),
        )
    }

    /** A synced event as another app writes it, with the iCalendar [lines] of its VEVENT. */
    protected fun TestApp.foreign(calendar: PlanCalendar, uid: String, vararg lines: String): LocalMeal {
        val ics = listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Other app//EN", "BEGIN:VEVENT", "UID:$uid") +
            "DTSTAMP:20261201T100000Z" + lines + listOf("END:VEVENT", "END:VCALENDAR")
        return synced(calendar, uid, ics.joinToString("\r\n", postfix = "\r\n"))
    }

    protected fun at(text: String) = LocalDateTime.parse(text).atZone(berlin)

    /** The stored meals of the plan calendar. */
    protected fun meals(): List<LocalMeal> = runBlocking {
        val calendar = app.planCalendars.calendar().first() ?: return@runBlocking emptyList()
        app.mealStore.meals(calendar.localId)
    }

    protected fun waitFor(text: String, substring: Boolean = false) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitForGone(text: String) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()
    }

    protected fun shown(text: String, substring: Boolean = false): Boolean {
        composeRule.waitForIdle()
        return composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    /** The slot row that adds a meal, by its accessibility label, such as "Add a meal: Dinner on Friday, …". */
    protected fun slot(label: String): SemanticsNodeInteraction {
        val row = hasContentDescription(label, substring = true) and hasClickAction()
        waitForWeek()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(row)
        return composeRule.onNode(row)
    }

    /** A node that lies in the slot row whose accessibility label contains [slot], such as "Dinner on Friday". */
    protected fun inSlot(slot: String): SemanticsMatcher = hasAnyAncestor(hasContentDescription(slot, substring = true))

    /** Scrolls the week until the node with [text] is composed. */
    protected fun scrollTo(text: String, substring: Boolean = false) {
        waitForWeek()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = substring))
    }

    /** Waits until the week is loaded and can be scrolled. */
    private fun waitForWeek() = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty()
    }

    /** Opens the plan's menu and taps [label]. */
    protected fun openMenuItem(label: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasContentDescription("More options")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasContentDescription("More options")).performClick()
        click(label)
    }

    /** Waits until the app asked for a sync after a local change, which it does right after storing it. */
    protected fun waitForSync() = composeRule.waitUntil(5_000) {
        // The view model asks on the main thread once the database write returns; Compose may already be idle then.
        ShadowLooper.idleMainLooper()
        "afterLocalChange" in app.sync.calls.toList()
    }

    /** The system back gesture. */
    protected fun pressBack() {
        composeRule.runOnUiThread { checkNotNull(back).onBackPressed() }
        composeRule.waitForIdle()
    }

    protected fun click(text: String) {
        waitFor(text)
        composeRule.onNodeWithText(text).performClick()
    }

    companion object {
        /**
         * The screen of the plan tests: tall enough for most of the week, at the default width, because Robolectric
         * never settles a text field in a dialog on screens wider than 320dp.
         */
        const val SCREEN = "en-h1400dp"
        const val SCREEN_DE = "de-h1400dp"

        /** A phone screen on which a week is taller than the screen. */
        const val SMALL_SCREEN = "en-w400dp-h640dp"
    }
}

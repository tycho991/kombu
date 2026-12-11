package io.github.tycho991.kombu.ui.household

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.core.app.ApplicationProvider
import io.github.tycho991.kombu.caldavclient.DonePerson
import io.github.tycho991.kombu.chores.Completion
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TickResult
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Tasks 4.1 and 4.2 of chores-by-tag: a scanned tag shows the household area, which ticks off its chore or opens its
 * room, or says why not (spec chore-tags and the navigation delta, design D3).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class ChoreTagScanTest : HouseholdTestBase() {
    private lateinit var haushalt: LocalTaskList
    private var sink = 0L

    private fun startWithChores(
        area: Area = Area.HOUSEHOLD,
        writable: Boolean = true,
        prepare: TestApp.() -> Unit = {},
    ) = start(area) {
        haushalt = choreList(writable = writable)
        sink = syncedChore(haushalt, "sink", "Clean the sink", "Kitchen", today)
        syncedChore(haushalt, "tub", "Scrub the tub", "Bath", today.plusDays(3))
        prepare()
    }

    private fun completions(): List<Completion> = runBlocking { app.chores.completions(haushalt.localId).first() }

    private fun scan(tag: AppLink) {
        outsideLink = tag
        composeRule.waitForIdle()
    }

    private fun minutesLater(minutes: Long) {
        app.now += minutes * 60_000
    }

    // "Scanning a chore's tag"

    @Test
    fun aChoreTagTicksTheChoreOffForThePersonWithUndo() {
        startWithChores()

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” done")
        assertEquals(listOf("alex"), completions().map { it.login })
        assertNull(app.dependencies.householdRequests.pending.value)
        click("Undo")
        composeRule.waitUntil(5_000) { completions().isEmpty() }
    }

    @Test
    fun aChoreNotDueYetIsTickedOffToo() {
        startWithChores()

        scan(AppLink.ChoreTag("tub"))

        waitFor("“Scrub the tub” done")
        assertEquals(1, completions().size)
    }

    @Test
    fun aTagScannedInTheRecipesOpensTheHouseholdAboveThemAndBackReturns() {
        startWithChores(Area.RECIPES) { recipe("Linsensuppe") }
        waitFor("Linsensuppe")

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” done")
        assertEquals(1, completions().size)
        pressBack()
        waitFor("Linsensuppe")
    }

    @Test
    fun aTagScannedDuringCookingLeavesCookingModeBelow() {
        var soup = 0L
        startWithChores(Area.RECIPES) { soup = recipe("Linsensuppe") }
        scan(AppLink.Cooking(soup, 1))
        waitFor("Step 1 of 1")

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” done")
        assertFalse(shown("Step 1 of 1"))
        pressBack()
        waitFor("Step 1 of 1")
    }

    @Test
    fun aTagScannedOverTheChoreListChoiceClosesIt() {
        startWithChores()
        openMenuItem("Choose chore list")
        waitFor("Chore list")

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” done")
        assertFalse(shown("Chore list"))
    }

    @Test
    fun aScanIsNotRepeatedWhenTheScreenIsRestored() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Context>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        app = apps.create()
        app.zone = berlin
        app.now = Instant.parse("2026-12-02T09:00:00Z").toEpochMilli()
        runBlocking { app.shopping.setLastArea(Area.HOUSEHOLD) }
        haushalt = app.choreList()
        app.syncedChore(haushalt, "sink", "Clean the sink", "Kitchen", today)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            KombuTheme { KombuApp(app.dependencies, link = outsideLink, onLinkHandled = { outsideLink = null }) }
        }
        scan(AppLink.ChoreTag("sink"))
        waitFor("“Clean the sink” done")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(1, completions().size)
    }

    // "A chore just done is not done twice"

    @Test
    fun aSecondScanWithinTenMinutesCountsNothing() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        waitFor("“Clean the sink” done")
        minutesLater(5)

        scan(AppLink.ChoreTag("sink"))

        waitFor("You just did “Clean the sink” at ", substring = true)
        assertEquals(1, completions().size)
    }

    @Test
    fun aChoreSomeoneElseJustDidIsNotDoneAgain() {
        startWithChores {
            assertTrue(runBlocking { chores.tick(sink, DonePerson("sam", "Sam")) } is TickResult.Done)
        }
        minutesLater(3)

        scan(AppLink.ChoreTag("sink"))

        waitFor("Sam just did “Clean the sink” at ", substring = true)
        assertEquals(listOf("sam"), completions().map { it.login })
    }

    @Test
    fun afterTenMinutesTheScanCountsAgain() {
        startWithChores {
            runBlocking { chores.tick(sink, DonePerson("sam", "Sam")) }
        }
        minutesLater(11)

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” done")
        assertEquals(listOf("sam", "alex"), completions().map { it.login })
    }

    // "Scanning a room's tag" and the navigation delta

    @Test
    fun aRoomTagOpensTheRoomAndTicksNothing() {
        startWithChores()

        scan(AppLink.RoomTag("Bath"))

        waitFor("Scrub the tub")
        assertFalse(shown("Clean the sink"))
        assertTrue(completions().isEmpty())
        pressBack()
        waitFor("Kitchen")
    }

    @Test
    fun twoScansInTheHouseholdKeepOneHouseholdArea() {
        startWithChores()
        scan(AppLink.ChoreTag("tub"))
        waitFor("“Scrub the tub” done")

        scan(AppLink.RoomTag("Kitchen"))

        waitFor("Clean the sink")
        assertFalse(shown("Bath"))
        pressBack()
        waitFor("Bath")
    }

    // "Tags that lead nowhere"

    @Test
    fun aTagOfADeletedChoreSaysThatItIsNotInTheList() {
        startWithChores()

        scan(AppLink.ChoreTag("hob"))

        waitFor("This tag's chore is not in your chore list.", substring = true)
        assertTrue(completions().isEmpty())
    }

    @Test
    fun aTagOfARenamedRoomNamesTheRoom() {
        startWithChores { runBlocking { chores.renameRoom(haushalt.localId, "Bath", "Bathroom") } }

        scan(AppLink.RoomTag("Bath"))

        waitFor("The room “Bath” is not in your chore list.", substring = true)
    }

    @Test
    fun anUnreadableTagSaysSo() {
        startWithChores()

        scan(AppLink.UnknownTag)

        waitFor("Kombu cannot read this tag.")
    }

    // "Scans that cannot tick off"

    @Test
    fun withoutAChoreListTheAreaOffersTheChoiceAndRecordsNothing() {
        start(Area.RECIPES)

        scan(AppLink.ChoreTag("sink"))

        waitFor("Share the housework")
        assertTrue(shown("Choose chore list"))
        assertNull(app.dependencies.householdRequests.pending.value)
    }

    @Test
    fun aReadOnlyListPointsTheScanOutAsARefusedEdit() {
        startWithChores(writable = false)

        scan(AppLink.ChoreTag("sink"))

        waitFor("“Clean the sink” was not saved because the chore list can only be read.")
        assertTrue(completions().isEmpty())
    }
}

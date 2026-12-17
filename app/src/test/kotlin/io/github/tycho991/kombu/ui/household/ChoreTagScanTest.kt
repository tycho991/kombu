package io.github.tycho991.kombu.ui.household

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
 * Tasks 4.1 to 4.3 of chores-by-tag: a scanned tag shows the household area, which asks whether to tick off its chore
 * or opens its room, or says why not (spec chore-tags and the navigation delta, design D3).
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

    /** Waits for the question about the chore [name] after a scan. */
    private fun asked(name: String) = waitFor("Mark “$name” as done?")

    /** Confirms the question about the chore [name]. */
    private fun confirm(name: String) {
        asked(name)
        composeRule.onNode(hasText("Done") and hasAnyAncestor(isDialog())).performClick()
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

        asked("Clean the sink")
        assertTrue(shown("Due · due today · every week"))
        assertTrue(completions().isEmpty())
        assertNull(app.dependencies.householdRequests.pending.value)
        confirm("Clean the sink")
        waitFor("“Clean the sink” done")
        assertEquals(listOf("alex"), completions().map { it.login })
        click("Undo")
        composeRule.waitUntil(5_000) { completions().isEmpty() }
    }

    @Test
    fun aChoreNotDueYetIsTickedOffToo() {
        startWithChores()

        scan(AppLink.ChoreTag("tub"))

        confirm("Scrub the tub")
        waitFor("“Scrub the tub” done")
        assertEquals(1, completions().size)
    }

    @Test
    fun aTagScannedInTheRecipesOpensTheHouseholdAboveThemAndBackReturns() {
        startWithChores(Area.RECIPES) { recipe("Linsensuppe") }
        waitFor("Linsensuppe")

        scan(AppLink.ChoreTag("sink"))

        confirm("Clean the sink")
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

        asked("Clean the sink")
        assertFalse(shown("Step 1 of 1"))
        confirm("Clean the sink")
        waitFor("“Clean the sink” done")
        pressBack()
        waitFor("Step 1 of 1")
    }

    @Test
    fun aTagScannedOverTheChoreListChoiceOpensTheHouseholdAboveIt() {
        startWithChores()
        openMenuItem("Choose chore list")
        waitFor("Chore list")

        scan(AppLink.ChoreTag("sink"))

        asked("Clean the sink")
        assertFalse(shown("Chore list"))
        cancel()
        pressBack()
        waitFor("Chore list")
    }

    // "Where a scan shows the household area" (tag-scan-keeps-screens)

    /** Task 1.4 of tag-scan-keeps-screens: a scan closes the settings no more; the household area on top asks. */
    @Test
    fun aTagScannedOverSettingsAboveTheHouseholdOpensAnotherOnTop() {
        startWithChores()
        openMenuItem("Settings")
        waitFor("Sign out")

        scan(AppLink.ChoreTag("sink"))

        asked("Clean the sink")
        cancel()
        pressBack()
        waitFor("Sign out")
        pressBack()
        waitFor("Bath")
        assertTrue(completions().isEmpty())
    }

    /** Task 1.4 of tag-scan-keeps-screens: an editor with unsaved changes above the household area keeps them. */
    @Test
    fun aTagScannedOverAnEditorKeepsItsChanges() {
        startWithChores()
        outsideLink = AppLink.Import("Pfannkuchen\n\nZUTATEN\n• 200 g Mehl")
        composeRule.waitUntil(WAIT) { count(nameField()) == 1 }
        composeRule.onNode(nameField()).performTextReplacement("Crêpes")

        scan(AppLink.RoomTag("Kitchen"))

        waitFor("Clean the sink")
        pressBack()
        waitFor("Bath")
        pressBack()
        waitFor("Crêpes")
        assertEquals(1, count(nameField()))
    }

    /**
     * Task 5.1 of tag-scan-keeps-screens: a household area a tag opened above other screens offers no area bar, since
     * switching areas would drop the screens below (design D5), but a back arrow; back to the root brings the bar back.
     */
    @Test
    fun aHouseholdAboveOtherScreensOffersNoAreaBar() {
        startWithChores(Area.RECIPES) { recipe("Linsensuppe") }
        waitFor("Shopping")

        scan(AppLink.RoomTag("Kitchen"))

        waitFor("Clean the sink")
        assertFalse(shown("Shopping"))
        pressBack()
        waitFor("Bath")
        assertFalse(shown("Shopping"))
        composeRule.onNode(hasContentDescription("Back")).performClick()
        waitFor("Linsensuppe")
        assertTrue(shown("Shopping"))
    }

    /** Task 2.1 of tag-scan-keeps-screens: a room tag ends the renaming of another room, which keeps its name. */
    @Test
    fun aRoomTagClosesTheRenamingOfAnotherRoom() {
        startWithChores()
        click("Bath")
        composeRule.onNode(hasContentDescription("Rename room")).performClick()
        waitFor("Rename room")

        scan(AppLink.RoomTag("Kitchen"))

        waitFor("Clean the sink")
        assertFalse(shown("Rename room"))
        pressBack()
        waitFor("Bath")
        assertTrue(shown("Kitchen"))
    }

    private fun nameField(): SemanticsMatcher = hasSetTextAction() and hasText("Name")

    /** Says no to the open question about a scanned chore. */
    private fun cancel() {
        composeRule.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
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
        asked("Clean the sink")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        // The request was taken once: restoring neither repeats it nor records anything. (A real configuration
        // change keeps the view model and so the question; this emulation starts a new one.)
        assertTrue(count(hasText("Mark “Clean the sink” as done?")) <= 1)
        assertNull(app.dependencies.householdRequests.pending.value)
        assertTrue(completions().isEmpty())
    }

    @Test
    fun cancellingTheQuestionRecordsNothing() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        asked("Clean the sink")

        click("Cancel")

        waitForGone("Mark “Clean the sink” as done?")
        assertTrue(completions().isEmpty())
        assertFalse(shown("“Clean the sink” done"))
    }

    @Test
    fun aSecondScanReplacesTheQuestion() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        asked("Clean the sink")

        scan(AppLink.ChoreTag("tub"))

        confirm("Scrub the tub")
        waitFor("“Scrub the tub” done")
        assertFalse(shown("Mark “Clean the sink” as done?"))
        assertEquals(1, completions().size)
    }

    @Test
    fun aScanThatCannotAskLeavesTheOpenQuestion() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        asked("Clean the sink")

        scan(AppLink.ChoreTag("hob"))

        waitFor("This tag's chore is not in your chore list.", substring = true)
        assertTrue(shown("Mark “Clean the sink” as done?"))
    }

    @Test
    fun aCompletionThatArrivesWhileAskingIsPointedOutOnConfirming() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        asked("Clean the sink")

        assertTrue(runBlocking { app.chores.tick(sink, DonePerson("sam", "Sam")) } is TickResult.Done)
        confirm("Clean the sink")

        waitFor("Sam just did “Clean the sink” at ", substring = true)
        assertEquals(listOf("sam"), completions().map { it.login })
    }

    // "A chore just done is not done twice"

    @Test
    fun aSecondScanWithinTenMinutesCountsNothing() {
        startWithChores()
        scan(AppLink.ChoreTag("sink"))
        confirm("Clean the sink")
        waitFor("“Clean the sink” done")
        minutesLater(5)

        scan(AppLink.ChoreTag("sink"))

        waitFor("You just did “Clean the sink” at ", substring = true)
        assertFalse(shown("Mark “Clean the sink” as done?"))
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
        assertFalse(shown("Mark “Clean the sink” as done?"))
        assertEquals(listOf("sam"), completions().map { it.login })
    }

    @Test
    fun afterTenMinutesTheScanCountsAgain() {
        startWithChores {
            runBlocking { chores.tick(sink, DonePerson("sam", "Sam")) }
        }
        minutesLater(11)

        scan(AppLink.ChoreTag("sink"))

        confirm("Clean the sink")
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
        confirm("Scrub the tub")
        waitFor("“Scrub the tub” done")

        scan(AppLink.RoomTag("Kitchen"))

        waitFor("Clean the sink")
        assertFalse(shown("Bath"))
        pressBack()
        waitFor("Bath")
    }

    /**
     * Task 2.2 of no-equal-keys: the settings opened from a household a tag opened above the settings are a screen of
     * their own; the earlier settings keep their open question (spec navigation, "A tap opens a screen of its own when
     * an equal one is further down").
     */
    @Test
    fun settingsFromAHouseholdATagOpenedAreAScreenOfTheirOwn() {
        startWithChores(Area.SHOPPING)
        openMenuItem("Settings")
        click("Sign out")
        waitFor("Sign out?")
        scan(AppLink.RoomTag("Kitchen"))
        waitFor("Clean the sink")

        openMenuItem("Settings")

        waitFor("Sign out")
        assertFalse(shown("Sign out?"))
        pressBack()
        waitFor("Clean the sink")
        pressBack()
        waitFor("Bath")
        pressBack()
        waitFor("Sign out?")
        click("Cancel")
        pressBack()
        waitFor("No list chosen yet.", substring = true)
        assertFalse(shown("Sign out"))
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

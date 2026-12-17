package io.github.tycho991.kombu.ui.household

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.tags.NfcAvailability
import io.github.tycho991.kombu.tags.TagWriteResult
import io.github.tycho991.kombu.tags.fileKey
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Tasks 5.1 to 5.3 of chores-by-tag: making a tag for a chore or a room, writing it to an NFC tag and showing it as a
 * QR code to share (spec chore-tags "Making a tag", "Writing an NFC tag", "Phones without NFC" and "QR code of a tag",
 * design D4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class ChoreTagMakeTest : HouseholdTestBase() {
    private lateinit var haushalt: LocalTaskList

    private fun startWithChores(prepare: TestApp.() -> Unit = {}) = start(Area.HOUSEHOLD) {
        haushalt = choreList()
        syncedChore(haushalt, "hob", "Wipe the hob", "Kitchen", today)
        oneOff(haushalt, "lamp", "Change the lamp", "Kitchen")
        syncedChore(haushalt, "plants", "Water the plants", null, today)
        prepare()
    }

    /** Opens the sheet of the chore [name] in [room] and chooses to make a tag. */
    private fun tagChore(room: String, name: String) {
        click(room)
        click(name)
        waitFor("Edit chore")
        click("Make a tag")
        waitFor("Tag for “$name”")
    }

    private fun tagRoom(room: String) {
        click(room)
        composeRule.waitUntil(WAIT) { count(hasContentDescription("Make a tag")) == 1 }
        composeRule.onNode(hasContentDescription("Make a tag")).performClick()
        waitFor("Tag for “$room”")
    }

    private fun hold(result: TagWriteResult) {
        composeRule.runOnUiThread { app.tagWriter.hold(result) }
        composeRule.waitForIdle()
    }

    private fun nextStarted(): Intent? = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
        .nextStartedActivity

    // "Making a tag"

    @Test
    fun theSheetOfAChoreOffersAnNfcTagAndAQrCode() {
        startWithChores()

        tagChore("Kitchen", "Wipe the hob")

        assertTrue(shown("Scanning the tag ticks off this chore."))
        assertTrue(shown("Write NFC tag"))
        assertTrue(shown("Show QR code"))
        // The chore sheet made way for the tag sheet.
        assertFalse(shown("Edit chore"))
    }

    @Test
    fun aTagWaitsUntilChangesInTheSheetAreSaved() {
        startWithChores()
        click("Kitchen")
        click("Wipe the hob")
        waitFor("Edit chore")

        composeRule.onNode(hasSetTextAction() and hasText("Wipe the hob")).performTextReplacement("Clean the hob")

        composeRule.onNode(hasText("Make a tag") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun aOneOffTaskOffersNoTag() {
        startWithChores()
        click("Kitchen")
        click("Change the lamp")
        waitFor("Edit chore")

        assertFalse(shown("Make a tag"))
    }

    @Test
    fun anOpenRoomOffersATagButTheTasksWithoutARoomDoNot() {
        startWithChores()

        tagRoom("Kitchen")
        assertTrue(shown("Scanning the tag opens this room."))
        click("Close")
        waitForGone("Tag for “Kitchen”")
        pressBack()

        click("Without a room")
        waitFor("Water the plants")
        assertEquals(0, count(hasContentDescription("Make a tag")))
    }

    // "Phones without NFC"

    @Test
    fun withoutNfcOnlyTheQrCodeIsOffered() {
        startWithChores { tagWriter.availability = NfcAvailability.NONE }

        tagChore("Kitchen", "Wipe the hob")

        assertFalse(shown("Write NFC tag"))
        assertTrue(shown("Show QR code"))
    }

    @Test
    fun withNfcTurnedOffWritingOffersTheSystemSetting() {
        startWithChores { tagWriter.availability = NfcAvailability.OFF }
        tagChore("Kitchen", "Wipe the hob")

        click("Write NFC tag")

        waitFor("NFC is turned off. Turn it on to write a tag.")
        assertNull(app.tagWriter.writing)
        click("Open NFC settings")
        assertEquals(Settings.ACTION_NFC_SETTINGS, nextStarted()?.action)
    }

    /**
     * Task 3.2 of tag-scan-keeps-screens; spec chore-tags, "NFC turned on or off while writing", scenario
     * "NFC turned on while writing".
     */
    @Test
    fun nfcTurnedOnWhileTheSheetIsOpenStartsWriting() {
        startWithChores { tagWriter.availability = NfcAvailability.OFF }
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("NFC is turned off. Turn it on to write a tag.")

        app.tagWriter.availability = NfcAvailability.ON
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)

        waitUntil("writing starts") { app.tagWriter.writing != null }
        waitFor("Hold an NFC tag", substring = true)
    }

    /** Spec chore-tags, "NFC turned on or off while writing", scenario "NFC turned off and on again". */
    @Test
    fun nfcTurnedOffAndOnWhileTheSheetIsOpenStopsWritingAndStartsAfresh() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")
        hold(TagWriteResult.WRITTEN)
        waitFor("Tag written. You can hold another tag to the phone to write it too.")

        app.tagWriter.availability = NfcAvailability.OFF
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)
        waitFor("NFC is turned off. Turn it on to write a tag.")
        assertNull(app.tagWriter.writing)
        app.tagWriter.availability = NfcAvailability.ON
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)

        waitFor("Hold an NFC tag to the back of the phone.")
        assertEquals("kombu://chore/hob", app.tagWriter.writing)
        assertEquals(2, app.tagWriter.starts)
    }

    /** Task 1.2 of nfc-write-state: the state is read on resume, and writing starts only once. */
    @Test
    fun nfcTurnedOnWhileKombuWasAwayStartsWritingOnceOnResume() {
        startWithChores { tagWriter.availability = NfcAvailability.OFF }
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("NFC is turned off. Turn it on to write a tag.")
        val lifecycle = resumedActivity().lifecycle as LifecycleRegistry

        composeRule.runOnUiThread { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        assertNull(app.tagWriter.writing)
        app.tagWriter.availability = NfcAvailability.ON
        composeRule.runOnUiThread { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }

        assertEquals("kombu://chore/hob", app.tagWriter.writing)
        waitFor("Hold an NFC tag to the back of the phone.")
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)
        composeRule.waitForIdle()
        assertEquals(1, app.tagWriter.starts)
        assertEquals("kombu://chore/hob", app.tagWriter.writing)
    }

    /** Task 1.3 of nfc-write-state: NFC turned off while Kombu was away also forgets the last outcome. */
    @Test
    fun nfcTurnedOffWhileKombuWasAwayForgetsTheLastOutcome() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")
        hold(TagWriteResult.WRITTEN)
        waitFor("Tag written. You can hold another tag to the phone to write it too.")
        val lifecycle = resumedActivity().lifecycle as LifecycleRegistry

        composeRule.runOnUiThread { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        app.tagWriter.availability = NfcAvailability.OFF
        composeRule.runOnUiThread { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
        waitFor("NFC is turned off. Turn it on to write a tag.")
        app.tagWriter.availability = NfcAvailability.ON
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)

        waitFor("Hold an NFC tag to the back of the phone.")
        assertEquals("kombu://chore/hob", app.tagWriter.writing)
    }

    /** Task 1.3 of nfc-write-state: a result that arrives after its writing stopped is dropped. */
    @Test
    fun aResultArrivingAfterWritingStoppedIsDropped() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")

        app.tagWriter.availability = NfcAvailability.OFF
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)
        waitFor("NFC is turned off. Turn it on to write a tag.")
        composeRule.runOnUiThread { app.tagWriter.answerLate(TagWriteResult.LOST) }
        app.tagWriter.availability = NfcAvailability.ON
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)

        waitFor("Hold an NFC tag to the back of the phone.")
        assertEquals(2, app.tagWriter.starts)
    }

    /** Task 1.4 of nfc-write-state: a tag written just before Kombu left the front still reports. */
    @Test
    fun aTagWrittenJustBeforeAPauseStillReports() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")
        val lifecycle = resumedActivity().lifecycle as LifecycleRegistry

        composeRule.runOnUiThread {
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            app.tagWriter.answerLate(TagWriteResult.WRITTEN)
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        waitFor("Tag written. You can hold another tag to the phone to write it too.")
        assertEquals("kombu://chore/hob", app.tagWriter.writing)
    }

    /** Task 1.5 of nfc-write-state: a result from before a pause is dropped once NFC was seen off. */
    @Test
    fun aResultFromBeforeAPauseIsDroppedOnceNfcWasSeenOff() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")
        val lifecycle = resumedActivity().lifecycle as LifecycleRegistry

        composeRule.runOnUiThread { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        app.tagWriter.availability = NfcAvailability.OFF
        composeRule.runOnUiThread {
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            app.tagWriter.answerLate(TagWriteResult.WRITTEN)
        }
        waitFor("NFC is turned off. Turn it on to write a tag.")
        app.tagWriter.availability = NfcAvailability.ON
        composeRule.mainClock.advanceTimeBy(NFC_CHECK)

        waitFor("Hold an NFC tag to the back of the phone.")
    }

    /** The activity the rule shows Kombu in; its lifecycle is what the sheet follows. */
    private fun resumedActivity(): ComponentActivity {
        var activity: ComponentActivity? = null
        composeRule.runOnUiThread {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .single() as ComponentActivity
        }
        return checkNotNull(activity)
    }

    // "Writing an NFC tag"

    @Test
    fun writingATagWritesTheChoreLinkAndScanningItTicksTheChoreOff() {
        startWithChores()
        tagChore("Kitchen", "Wipe the hob")

        click("Write NFC tag")

        waitFor("Hold an NFC tag to the back of the phone.")
        assertEquals("kombu://chore/hob", app.tagWriter.writing)
        hold(TagWriteResult.WRITTEN)
        waitFor("Tag written. You can hold another tag to the phone to write it too.")
        click("Close")
        waitForGone("Tag for “Wipe the hob”")
        assertNull(app.tagWriter.writing)

        outsideLink = AppLink.ChoreTag("hob")
        waitFor("Mark “Wipe the hob” as done?")
        composeRule.onNode(hasText("Done") and hasAnyAncestor(isDialog())).performClick()
        waitFor("“Wipe the hob” done")
        assertEquals(1, runBlocking { app.chores.completions(haushalt.localId).first() }.size)
    }

    @Test
    fun aTagThatCannotBeWrittenIsPointedOutAndWritingGoesOn() {
        startWithChores()
        tagRoom("Kitchen")
        click("Write NFC tag")
        waitFor("Hold an NFC tag to the back of the phone.")
        assertEquals("kombu://room/Kitchen", app.tagWriter.writing)

        hold(TagWriteResult.READ_ONLY)
        waitFor("This tag is locked and cannot be written. Hold another tag to the phone.")
        hold(TagWriteResult.TOO_SMALL)
        waitFor("The link does not fit on this tag. Hold a larger tag to the phone.")
        hold(TagWriteResult.NOT_NDEF)
        waitFor("This tag cannot hold a link. Hold another tag to the phone.")
        hold(TagWriteResult.LOST)
        waitFor("The tag was taken away too soon. Hold it to the phone again.")
        assertEquals("kombu://room/Kitchen", app.tagWriter.writing)
        hold(TagWriteResult.WRITTEN)
        waitFor("Tag written. You can hold another tag to the phone to write it too.")
        assertEquals(1, app.tagWriter.starts)
    }

    // "QR code of a tag"

    @Test
    fun theQrCodeShowsTheNameAndIsSharedAsAnImageOnly() {
        startWithChores()
        tagRoom("Kitchen")

        click("Show QR code")

        composeRule.waitUntil(WAIT) { count(hasContentDescription("QR code for “Kitchen”")) == 1 }
        click("Share")
        var chooser: Intent? = null
        waitUntil("the share sheet opens") {
            chooser = chooser ?: nextStarted()
            chooser != null
        }
        assertEquals(Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION") // The typed overload needs API 33; Robolectric runs the tests on API 36 anyway.
        val send = checkNotNull(chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        @Suppress("DEPRECATION") // As above.
        val image = checkNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals("content", image.scheme)
        assertEquals("kombu-tag-${fileKey("kombu://room/Kitchen")}.png", image.lastPathSegment)
        assertEquals("${ApplicationProvider.getApplicationContext<Context>().packageName}.tags", image.authority)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertNull(send.getStringExtra(Intent.EXTRA_TEXT))
        assertNull(send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun anImageThatCannotBeStoredIsPointedOut() {
        startWithChores()
        // A file where the image folder belongs makes writing the image fail.
        val cache = ApplicationProvider.getApplicationContext<Context>().cacheDir
        File(cache, "tags").apply { deleteRecursively() }.writeText("in the way")
        tagRoom("Kitchen")
        click("Show QR code")

        click("Share")

        waitFor("Kombu could not save the image. Free some storage and try again.")
        assertNull(nextStarted())
    }

    /** Task 3.3 of tag-scan-keeps-screens: a room whose link does not fit a QR code gets a message, not a crash. */
    @Test
    fun aNameTooLongForAQrCodeIsPointedOut() {
        val room = "Küche".repeat(LONG_NAME)
        startWithChores { syncedChore(haushalt, "long", "Sweep", room, today) }
        tagRoom(room)

        click("Show QR code")

        waitFor("This tag's link is too long for a QR code.")
        assertEquals(0, count(hasText("Share")))
    }

    private companion object {
        /** A little more than the sheet waits before it looks at NFC again. */
        const val NFC_CHECK = 1_500L

        /** Repetitions of a room name whose escaped link no QR code at level M holds. */
        const val LONG_NAME = 300
    }
}

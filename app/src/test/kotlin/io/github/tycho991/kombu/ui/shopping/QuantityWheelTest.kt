package io.github.tycho991.kombu.ui.shopping

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Task 6.3 of item-details-redesign: the ticks of the quantity wheel (spec "Feedback of the wheel"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w320dp-h640dp")
class QuantityWheelTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val ticks = mutableListOf<HapticFeedbackType>()

    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            ticks += hapticFeedbackType
        }
    }

    private var chosen by mutableIntStateOf(1)

    private var size by mutableIntStateOf(31)

    private var centerTaps = 0

    private fun show(enabled: Boolean = true) = composeRule.setContent {
        CompositionLocalProvider(LocalHapticFeedback provides haptics) {
            QuantityWheel(
                labels = (0 until size).map { if (it == 0) "none" else "$it" },
                position = chosen,
                unit = "Pieces",
                unitOpen = false,
                label = "Quantity",
                description = "$chosen",
                unitAction = "Choose unit",
                enabled = enabled,
                onChoose = { chosen = it },
                onCenterTap = { centerTaps++ },
            )
        }
    }

    private fun tap(position: Int) {
        composeRule.onNodeWithTag(wheelCellTag(position)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun eachPositionTurnedToTicksOnce() {
        show()
        composeRule.waitForIdle()
        assertEquals(emptyList<HapticFeedbackType>(), ticks)

        // From 1 to 4, one position at a time.
        tap(2)
        tap(3)
        tap(4)

        assertEquals(4, chosen)
        assertEquals(List(3) { HapticFeedbackType.SegmentFrequentTick }, ticks)
    }

    @Test
    fun aTapFurtherAwayChoosesItAndTicks() {
        show()
        composeRule.waitForIdle()

        tap(3)

        assertEquals(3, chosen)
        // One tick a frame at most: when the scroll passes 2 and 3 within one frame, both share a tick.
        assertTrue("ticks: $ticks", ticks.size in 1..2)
    }

    @Test
    fun aTapOnTheCenterOpensTheUnitsAndTurnsNothing() {
        show()
        composeRule.waitForIdle()

        tap(1)
        assertEquals(1, centerTaps)
        tap(2)

        assertEquals(1, centerTaps)
        assertEquals(2, chosen)
        assertEquals(List(1) { HapticFeedbackType.SegmentFrequentTick }, ticks)
    }

    @Test
    fun aChangeFromOutsideMovesTheWheelWithoutTicks() {
        show()
        composeRule.waitForIdle()

        chosen = 20
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(wheelCellTag(20)).assertExists()

        assertEquals(20, chosen)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun aChangeFromOutsideWhileTheUserHoldsTheWheelFollowsWhenItRests() {
        show()
        composeRule.waitForIdle()
        val wheel = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG)

        wheel.performTouchInput {
            down(center)
            moveBy(Offset(-viewConfiguration.touchSlop - 20f, 0f))
            moveBy(Offset(-40f, 0f))
        }
        // Another unit while a finger still holds the wheel: a scroll from code cannot interrupt the hand.
        chosen = 20
        composeRule.waitForIdle()
        wheel.performTouchInput {
            moveBy(Offset(-40f, 0f))
            up()
        }
        composeRule.waitForIdle()

        assertEquals(20, chosen)
        assertEquals(20, centeredCell())
    }

    @Test
    fun aScrollRightAfterAMoveFromOutsideLeavesTheWheelOnWhatIsChosen() {
        show()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        // Another unit, and right after it a scroll without animation, as a screen reader's scroll to an index.
        chosen = 20
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(7, chosen)
        assertEquals(7, centeredCell())
    }

    @Test
    fun aShorterWheelFromOutsideChoosesNothing() {
        chosen = 25
        show()
        composeRule.waitForIdle()

        // Another unit: fewer positions and no quantity, while the list still sits beyond its new end.
        size = 10
        chosen = 0
        composeRule.waitForIdle()

        assertEquals(0, chosen)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
        composeRule.onNodeWithTag(wheelCellTag(0)).assertExists()
    }

    @Test
    fun aScreenReaderStepChoosesWithoutTicks() {
        show()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        composeRule.waitForIdle()

        assertEquals(2, chosen)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }

    @Test
    fun aSecondTapDuringTheFirstLeavesTheWheelOnWhatIsChosen() {
        show()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(wheelCellTag(3)).performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(wheelCellTag(2)).performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // A touch during the scroll stops it, as in any list; what matters is that the wheel shows what is chosen,
        // and that the tap during the turn did not open the units.
        assertEquals(centeredCell(), chosen)
        assertEquals(0, centerTaps)
    }

    /** The position whose cell is closest to the center of the wheel. */
    private fun centeredCell(): Int {
        val wheel = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).getBoundsInRoot()
        val center = (wheel.left + wheel.right) / 2
        return (0 until size).filter { count(hasTestTag(wheelCellTag(it))) > 0 }.minBy { position ->
            val cell = composeRule.onNodeWithTag(wheelCellTag(position)).getUnclippedBoundsInRoot()
            abs(((cell.left + cell.right) / 2 - center).value)
        }
    }

    private fun count(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    @Test
    fun aScrollWithoutTouchChoosesToo() {
        show()
        composeRule.waitForIdle()

        // A mouse wheel or keyboard scrolls the list without a drag; the list's own scroll action does the same.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        composeRule.waitForIdle()

        assertEquals(5, chosen)
        assertEquals(5, centeredCell())
        assertTrue("ticks $ticks", ticks.isNotEmpty())
    }

    @Test
    fun aScreenReaderScrollOfTheRowLandsOnANumber() {
        show()
        composeRule.waitForIdle()
        val row = composeRule.onNode(hasScrollToIndexAction())
        val cell = composeRule.onNodeWithTag(wheelCellTag(1)).getUnclippedBoundsInRoot().let { it.right - it.left }
        val cellPixels = with(composeRule.density) { cell.toPx() }

        // TalkBack's "scroll forward" on the row asks for a page, which ends between two numbers.
        row.performSemanticsAction(SemanticsActions.ScrollBy) { it(cellPixels * 2.6f, 0f) }
        composeRule.waitForIdle()

        assertEquals(4, chosen)
        assertEquals(4, centeredCell())
        assertCenteredExactly(4)

        row.performSemanticsAction(SemanticsActions.ScrollBy) { it(-cellPixels * 0.4f, 0f) }
        composeRule.waitForIdle()

        // Less than a number still moves by one, so that the action never does nothing.
        assertEquals(3, chosen)
        assertCenteredExactly(3)
    }

    /** Checks that the cell of [position] rests with its center on the wheel's center. */
    private fun assertCenteredExactly(position: Int) {
        val wheel = composeRule.onNodeWithTag(QUANTITY_WHEEL_TAG).getBoundsInRoot()
        val cell = composeRule.onNodeWithTag(wheelCellTag(position)).getUnclippedBoundsInRoot()
        val off = ((cell.left + cell.right) / 2 - (wheel.left + wheel.right) / 2).value
        assertTrue("cell $position is $off dp off the center", abs(off) < 1f)
    }

    @Test
    fun aDisabledWheelChoosesNothing() {
        show(enabled = false)
        composeRule.waitForIdle()

        tap(2)
        tap(1)

        assertEquals(1, chosen)
        assertEquals(0, centerTaps)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }
}

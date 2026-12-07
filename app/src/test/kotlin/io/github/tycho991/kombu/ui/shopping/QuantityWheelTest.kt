package io.github.tycho991.kombu.ui.shopping

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

    private fun show(enabled: Boolean = true) = composeRule.setContent {
        CompositionLocalProvider(LocalHapticFeedback provides haptics) {
            QuantityWheel(
                labels = (0 until size).map { if (it == 0) "none" else "$it" },
                position = chosen,
                label = "Quantity",
                description = "$chosen",
                enabled = enabled,
                onChoose = { chosen = it },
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
        assertTrue("ticks: $ticks", ticks.size in 1..2)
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
    fun aDisabledWheelChoosesNothing() {
        show(enabled = false)
        composeRule.waitForIdle()

        tap(2)

        assertEquals(1, chosen)
        assertEquals(emptyList<HapticFeedbackType>(), ticks)
    }
}

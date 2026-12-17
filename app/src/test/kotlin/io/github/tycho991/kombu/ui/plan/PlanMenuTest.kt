package io.github.tycho991.kombu.ui.plan

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 2.2 of settings-menu: the plan's area menu ends with "Settings" (spec app-settings, "Settings from every
 * area").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class PlanMenuTest : PlanTestBase() {
    /** Opens the menu once the plan has loaded, shown by [loaded], so the menu reflects the chosen calendar. */
    private fun openMenu(loaded: SemanticsMatcher) {
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(loaded).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("More options").performClick()
        waitFor("Settings")
    }

    private fun top(text: String) =
        composeRule.onNode(hasText(text) and hasAnyAncestor(isPopup())).getUnclippedBoundsInRoot().top

    @Test
    fun withoutACalendarTheMenuOffersTheChoiceAndSettings() {
        start()

        openMenu(hasText("Plan your meals together"))

        assertTrue(top("Choose plan calendar") < top("Settings"))
        assertTrue(!shown("Meal times"))
        click("Settings")
        waitFor("Sign out")
    }

    @Test
    fun withACalendarSettingsComesLast() {
        start { plan() }

        openMenu(hasScrollToNodeAction())

        assertTrue(top("Choose plan calendar") < top("Meal times"))
        assertTrue(top("Meal times") < top("Settings"))
    }
}

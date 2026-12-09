package io.github.tycho991.kombu.ui.household

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performClick
import io.github.tycho991.kombu.data.tasks.Area
import io.github.tycho991.kombu.ui.plan.PlanTestBase
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 2.4 of settings-menu: the household's area menu ends with "Settings" (spec app-settings, "Settings from every
 * area", "Before a list or calendar is chosen").
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PlanTestBase.SCREEN)
class HouseholdMenuTest : HouseholdTestBase() {
    private fun openMenu() {
        waitUntil("the area menu shown") { count(hasContentDescription("More options")) > 0 }
        composeRule.onNode(hasContentDescription("More options")).performClick()
        waitUntil("the menu open") { count(hasText("Settings") and hasAnyAncestor(isPopup())) > 0 }
    }

    private fun top(text: String) =
        composeRule.onNode(hasText(text) and hasAnyAncestor(isPopup())).getUnclippedBoundsInRoot().top

    @Test
    fun withoutAChoreListSettingsAreOffered() {
        start(Area.HOUSEHOLD)

        openMenu()

        assertTrue(top("Choose chore list") < top("Settings"))
        composeRule.onNode(hasText("Settings") and hasAnyAncestor(isPopup())).performClick()
        waitFor("Sign out")
    }

    @Test
    fun withAChoreListSettingsComeLast() {
        start(Area.HOUSEHOLD) { choreList("Haushalt") }
        waitFor("Haushalt")

        openMenu()

        assertTrue(top("Choose chore list") < top("Settings"))
    }
}

package io.github.tycho991.kombu.ui.report

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.tycho991.kombu.report.TestReporting
import io.github.tycho991.kombu.ui.FakeAccountService
import io.github.tycho991.kombu.ui.KombuApp
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.TestAppRule
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.testCredentials
import io.github.tycho991.kombu.ui.theme.KombuTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 6.1 of in-app-bug-reporter: the report button over every screen while the reporter is on, and the screen it
 * captures (spec bug-reporting, "Report button over every screen", design D6 and D8).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w400dp-h2000dp")
class ReporterHostTest {

    @get:Rule(order = 0)
    val folder = TemporaryFolder()

    // The rules below close the app and the reporting only after the composition that reads them is gone.
    @get:Rule(order = 1)
    val apps = TestAppRule()

    @get:Rule(order = 2)
    val reportingRule = object : ExternalResource() {
        override fun after() = test.close()
    }

    @get:Rule(order = 3)
    val composeRule = createComposeRule()

    private val test by lazy { TestReporting(folder.root) }
    private val button = hasContentDescription("Report a bug or a wish")

    private val cake = """{"name":"Kuchen","recipeIngredient":["Mehl"],"recipeInstructions":["Mehl sieben."]}"""

    private fun show(on: Boolean = true, signedIn: Boolean = true, link: (TestApp) -> AppLink? = { null }): TestApp {
        runBlocking { test.reporting.preferences.setEnabled(on, now = 0) }
        val accounts = FakeAccountService(signedIn = testCredentials.takeIf { signedIn })
        val created = apps.create(accounts, reporting = test.reporting)
        val opened = link(created)
        composeRule.setContent { KombuTheme { KombuApp(created.dependencies, link = opened) } }
        return created
    }

    private fun waitFor(text: String, substring: Boolean = false) = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForButton() = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()
    }

    /** Taps the button, writes a title and opens the preview; asserts that it names [screen]. */
    private fun reportFrom(screen: String) {
        waitForButton()
        composeRule.onNode(button).performClick()
        waitFor("Preview and send")
        composeRule.onNode(hasSetTextAction() and hasText("Title")).performTextInput("Something")
        composeRule.onNodeWithText("Preview and send").performClick()
        waitFor("| Screen | $screen |", substring = true)
    }

    @Test
    fun noButtonWhileTheReporterIsOff() {
        show(on = false)

        waitFor("Search recipes")
        composeRule.waitForIdle()
        composeRule.onNode(button).assertDoesNotExist()
    }

    @Test
    fun onASignedInScreenTheButtonReportsThatScreen() {
        show()
        waitFor("Search recipes")

        reportFrom("recipes / recipe list")
    }

    @Test
    fun inCookingModeTheButtonReportsCookingMode() {
        show { app -> AppLink.Cooking(app.insert(cake).localId, 1) }
        waitFor("Mehl sieben.")

        reportFrom("recipes / cooking mode")
    }

    @Test
    fun theLoginScreenHasTheButtonToo() {
        show(signedIn = false)
        waitFor("Nextcloud address")

        reportFrom("account / login: address")
    }

    @Test
    fun theShoppingListIsReportedAsSuch() {
        show()
        waitFor("Search recipes")
        composeRule.onNode(hasText("Shopping") and isSelectable()).performClick()
        waitFor("Shopping list")

        reportFrom("shopping / shopping list")
    }

    @Test
    fun theRecipeEditorIsReportedAsSuch() {
        show { AppLink.Import("Kuchen\n\nMehl") }
        waitFor("Save")

        reportFrom("recipes / recipe editor")
    }

    @Test
    fun theButtonHidesWhileTheSheetIsOpenAndReturnsWhenClosed() {
        show()
        waitFor("Search recipes")
        waitForButton()

        composeRule.onNode(button).performClick()
        waitFor("Preview and send")
        composeRule.onNode(button).assertDoesNotExist()
        composeRule.onNode(hasContentDescription("Close")).performClick()

        waitForButton()
    }
}

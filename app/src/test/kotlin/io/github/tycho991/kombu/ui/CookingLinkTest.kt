package io.github.tycho991.kombu.ui

import android.content.Intent
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import io.github.tycho991.kombu.timers.AndroidTimerSystem
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.appLink
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 4.5 of cooking-mode and task 2.2 of recipe-share-import: a timer notification opens cooking mode at its step
 * (design D6), and shared text opens the editor with its draft, also after a login (design D5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w400dp-h2000dp")
class CookingLinkTest {
    @get:Rule(order = 0)
    val apps = TestAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var link: AppLink? by mutableStateOf(null)
    private var handled = 0
    private var back: OnBackPressedDispatcher? = null

    private val cake = """{"name":"Kuchen","recipeIngredient":["Mehl"],
        "recipeInstructions":["Mehl sieben.","Eier unterrühren.","Backen."]}"""

    private fun show(): TestApp {
        val testApp = apps.create(FakeAccountService(signedIn = testCredentials))
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme {
                KombuApp(testApp.dependencies, link = link, onLinkHandled = {
                    handled++
                    link = null
                })
            }
        }
        return testApp
    }

    private fun shows(text: String) {
        composeRule.waitUntil(TIMEOUT) { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        // "Recipes" is both the list's title and the navigation bar's label (design D1 of shopping-list).
        composeRule.onAllNodesWithText(text).onFirst().assertIsDisplayed()
    }

    /** The recipe view, recognised by its labelled "Cook" button. */
    private fun showsRecipeView() {
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodes(hasContentDescription("Cook")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(" of 3", substring = true).assertDoesNotExist()
    }

    private fun pressBack() {
        composeRule.runOnUiThread { checkNotNull(back).onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun waitForHandled(count: Int) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (handled < count) {
            check(System.currentTimeMillis() < deadline) { "The link was not handled" }
            Thread.sleep(POLL_MILLIS)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun anIntentCarriesTheLinkOfItsNotification() {
        val intent = Intent()
            .putExtra(AndroidTimerSystem.EXTRA_LOCAL_ID, 7L)
            .putExtra(AndroidTimerSystem.EXTRA_STEP, 2)

        assertEquals(AppLink.Cooking(7, 2), intent.appLink())
        assertNull(Intent().appLink())
    }

    @Test
    fun aColdStartOpensTheStepAboveTheRecipeView() {
        val testApp = apps.create(FakeAccountService(signedIn = testCredentials))
        val localId = testApp.insert(cake).localId
        link = AppLink.Cooking(localId, 2)
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            KombuTheme { KombuApp(testApp.dependencies, link = link, onLinkHandled = { handled++ }) }
        }

        shows("Step 2 of 3")
        pressBack()
        showsRecipeView()
        pressBack()
        shows("Recipes")
    }

    @Test
    fun aNewIntentWhileRunningOpensTheStep() {
        val testApp = show()
        shows("Recipes")
        val localId = testApp.insert(cake).localId

        link = AppLink.Cooking(localId, 3)

        shows("Step 3 of 3")
        waitForHandled(1)
    }

    @Test
    fun cookingModeAlreadyOnTopIsNotOpenedTwice() {
        val testApp = show()
        val localId = testApp.insert(cake).localId
        link = AppLink.Cooking(localId, 1)
        shows("Step 1 of 3")
        waitForHandled(1)

        link = AppLink.Cooking(localId, 1)
        waitForHandled(2)

        pressBack()
        showsRecipeView()
    }

    @Test
    fun aDeletedRecipeOpensNothing() {
        show()
        shows("Recipes")

        link = AppLink.Cooking(99, 1)

        waitForHandled(1)
        shows("Recipes")
        composeRule.onNodeWithText("Step 1", substring = true).assertDoesNotExist()
    }

    @Test
    fun aSharedRecipeOpensTheEditorWithItsDraft() {
        show()
        shows("Recipes")

        link = AppLink.Import("Gemüsebrühe\nZUTATEN\n• 1000 g Wasser\nSCHRITTE\n1. Aufkochen.")

        shows("Gemüsebrühe")
        shows("1000 g Wasser")
        waitForHandled(1)
    }

    @Test
    fun aRecipeSharedWhileSignedOutOpensAfterTheLogin() {
        val testApp = apps.create(FakeAccountService())
        composeRule.setContent {
            KombuTheme { KombuApp(testApp.dependencies, link = link, onLinkHandled = { handled++ }) }
        }
        link = AppLink.Import("Gemüsebrühe\nZUTATEN\n• 1000 g Wasser")
        composeRule.waitForIdle()
        assertEquals(0, handled)

        testApp.accounts.accountState.value = testCredentials

        shows("Gemüsebrühe")
        waitForHandled(1)
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val POLL_MILLIS = 50L
    }
}

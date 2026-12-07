package io.github.tycho991.kombu.report

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.AreaSync
import io.github.tycho991.kombu.bugreport.BuildType
import io.github.tycho991.kombu.bugreport.Channel
import io.github.tycho991.kombu.bugreport.IssueText
import io.github.tycho991.kombu.bugreport.Report
import io.github.tycho991.kombu.bugreport.ReportKind
import io.github.tycho991.kombu.bugreport.Screen
import io.github.tycho991.kombu.bugreport.SyncOutcome
import io.github.tycho991.kombu.data.meals.MealSyncStatus
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.SyncStatus
import io.github.tycho991.kombu.data.tasks.TaskSyncStatus
import io.github.tycho991.kombu.ui.TestApp
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 6.2 of in-app-bug-reporter: the app state from the sources of the status light (design D6). */
@RunWith(RobolectricTestRunner::class)
class AppStateSourceTest {
    private val app = TestApp()

    @After
    fun close() = app.close()

    private fun source() = AppStateSource(
        testSystem,
        { "de-DE" },
        app.accounts.account.map { it != null },
        app.recipes.status(),
        app.taskLists.status(),
        app.planCalendars.status(),
    )

    @Test
    fun twoPendingItemsAndAnOfflineShoppingSyncAppearInTheState() = runBlocking {
        val list = app.taskLists.choose(app.lists.add("weekly", "Weekly"))
        app.tasks.create(list.localId, "Milk")
        app.tasks.create(list.localId, "Bread")
        app.taskStore.recordProblem(SyncProblem.Offline)

        val state = source().snapshot(Screen.SHOPPING_LIST)

        assertEquals(Screen.SHOPPING_LIST, state.screen)
        assertEquals(Area.SHOPPING, state.screen.area)
        assertEquals(AreaSync(Area.SHOPPING, SyncOutcome.OFFLINE, pending = 2), state.syncs[1])
        assertEquals(SyncOutcome.NOT_USED, state.syncs.single { it.area == Area.HOUSEHOLD }.outcome)
        assertEquals(SyncOutcome.NOT_USED, state.syncs.single { it.area == Area.PLAN }.outcome)
        assertEquals("de-DE", state.language)
    }

    @Test
    fun noNameFromTheAccountOrTheDataAppearsInTheRenderedState() = runBlocking {
        val list = app.taskLists.choose(app.lists.add("weekly", "Weekly"))
        app.tasks.create(list.localId, "Milk")
        app.taskStore.recordProblem(SyncProblem.ServerError(503))

        val state = source().snapshot(Screen.SHOPPING_LIST)
        val body = IssueText.of(Report(ReportKind.BUG, "Title", "", testSystem.version, state = state)).body

        listOf("alex", "cloud.example.org", "cloud.example.com", "Weekly", "Milk").forEach {
            assertFalse("$it in the state:\n$body", body.contains(it, ignoreCase = true))
        }
        assertEquals(true, body.contains("| Screen | shopping / shopping list |"))
        assertEquals(true, body.contains("shopping server error 503"))
    }

    @Test
    fun theStateNamesBuildAndOutcomesWithoutSignIn() {
        val state = appState(
            testSystem.copy(version = "0.2.0", debug = true),
            "en-US",
            Screen.LOGIN_ADDRESS,
            signedIn = false,
            SyncStatus(problem = SyncProblem.ServerError(503)),
            TaskSyncStatus(null, null, emptyList()),
            MealSyncStatus(null, null, null, 0, 0, 0),
        )

        assertEquals(Channel.STABLE, state.channel)
        assertEquals(BuildType.DEBUG, state.buildType)
        assertEquals(List(4) { SyncOutcome.NOT_USED }, state.syncs.map { it.outcome })
    }

    @Test
    fun aSignedInStateNamesEachOutcome() {
        val outcomes = listOf(
            SyncProblem.Offline to SyncOutcome.OFFLINE,
            SyncProblem.CredentialsRejected to SyncOutcome.CREDENTIALS_REJECTED,
            SyncProblem.CookbookMissing to SyncOutcome.COOKBOOK_MISSING,
            SyncProblem.CookbookTooOld("0.9") to SyncOutcome.COOKBOOK_TOO_OLD,
        )
        outcomes.forEach { (problem, outcome) ->
            val state = appState(
                testSystem,
                "en-US",
                Screen.RECIPE_LIST,
                signedIn = true,
                SyncStatus(problem = problem, pendingCount = 1, conflictCount = 2),
                TaskSyncStatus(null, null, emptyList()),
                MealSyncStatus(null, null, null, 0, 0, 0),
            )
            assertEquals(AreaSync(Area.RECIPES, outcome, pending = 1, conflicts = 2), state.syncs[0])
            assertEquals(Channel.DEV, state.channel)
        }
        val ok = appState(
            testSystem,
            "en-US",
            Screen.RECIPE_LIST,
            signedIn = true,
            SyncStatus(lastSuccessAt = 5_000L),
            TaskSyncStatus(null, null, emptyList()),
            MealSyncStatus(null, null, null, 0, 0, 0),
        )
        assertEquals(AreaSync(Area.RECIPES, SyncOutcome.OK, at = 5_000L), ok.syncs[0])
        assertEquals(
            SyncOutcome.NOT_RUN,
            appState(
                testSystem,
                "en-US",
                Screen.RECIPE_LIST,
                true,
                SyncStatus(),
                TaskSyncStatus(null, null, emptyList()),
                MealSyncStatus(null, null, null, 0, 0, 0),
            ).syncs[0].outcome,
        )
    }
}

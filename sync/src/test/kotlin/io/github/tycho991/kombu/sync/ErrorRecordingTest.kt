package io.github.tycho991.kombu.sync

import io.github.tycho991.kombu.bugreport.Area
import io.github.tycho991.kombu.bugreport.ErrorEntry
import io.github.tycho991.kombu.bugreport.ErrorKind
import io.github.tycho991.kombu.bugreport.ProblemKind
import io.github.tycho991.kombu.data.recipes.SyncProblem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Task 4.2 of in-app-bug-reporter: the runner records every sync that ends with a problem (design D7). */
class ErrorRecordingTest {
    private val recorded = mutableListOf<ErrorEntry>()

    private fun runner(recipes: SyncResult, tasks: SyncResult, meals: SyncResult = SyncResult.Success) =
        SyncRunner({ recipes }, { tasks }, { meals }, record = { recorded += it }, clock = { 1_000L })

    @Test
    fun anOfflineShoppingSyncRecordsOneEntry() = runTest {
        runner(SyncResult.Success, SyncResult.Failed(SyncProblem.Offline)).run()

        assertEquals(
            listOf(ErrorEntry(1_000L, Area.SHOPPING, ErrorKind.Problem(ProblemKind.OFFLINE))),
            recorded,
        )
    }

    @Test
    fun aRecipeServerErrorRecordsItsStatus() = runTest {
        runner(SyncResult.Failed(SyncProblem.ServerError(503)), SyncResult.Success).run()

        assertEquals(
            listOf(ErrorEntry(1_000L, Area.RECIPES, ErrorKind.Problem(ProblemKind.SERVER_ERROR, 503))),
            recorded,
        )
    }

    @Test
    fun aSuccessfulRunRecordsNothing() = runTest {
        runner(SyncResult.Success, SyncResult.NotSignedIn, SyncResult.Success).run()

        assertEquals(emptyList<ErrorEntry>(), recorded)
    }

    @Test
    fun everyProblemKindAndAreaIsRecorded() = runTest {
        runner(
            SyncResult.Failed(SyncProblem.CookbookTooOld("0.9.0")),
            SyncResult.Failed(SyncProblem.CredentialsRejected),
            SyncResult.Failed(SyncProblem.CookbookMissing),
        ).run()

        assertEquals(
            listOf(
                Area.RECIPES to ProblemKind.COOKBOOK_TOO_OLD,
                Area.SHOPPING to ProblemKind.CREDENTIALS_REJECTED,
                Area.PLAN to ProblemKind.COOKBOOK_MISSING,
            ),
            recorded.map { it.area to (it.kind as ErrorKind.Problem).problem },
        )
    }
}

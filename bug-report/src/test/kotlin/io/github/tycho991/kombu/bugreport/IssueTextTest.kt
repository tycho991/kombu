package io.github.tycho991.kombu.bugreport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Task 1.5 of in-app-bug-reporter: the issue text (spec bug-reporting, "The issue text", design D5). */
class IssueTextTest {
    private val state = AppState(
        version = "0.2.0-dev.12",
        channel = Channel.DEV,
        buildType = BuildType.RELEASE,
        androidRelease = "15",
        apiLevel = 35,
        manufacturer = "Google",
        model = "Pixel 8",
        language = "de-DE",
        screen = Screen.SHOPPING_LIST,
        signedIn = true,
        syncs = listOf(
            AreaSync(Area.RECIPES, SyncOutcome.OK, at = 1_765_100_400_000),
            AreaSync(Area.SHOPPING, SyncOutcome.OFFLINE, at = 1_765_100_460_000, pending = 2, conflicts = 1),
            AreaSync(Area.PLAN, SyncOutcome.SERVER_ERROR, status = 503),
            AreaSync(Area.HOUSEHOLD, SyncOutcome.NOT_USED, pending = 1),
        ),
    )

    private val log = ErrorLog(
        listOf(
            ErrorEntry.problem(ProblemKind.OFFLINE, Area.SHOPPING, 1_765_100_467_000),
            ErrorEntry(
                1_765_101_150_000,
                Area.HOUSEHOLD,
                ErrorKind.Caught(listOf("java.lang.IllegalStateException")),
                listOf("io.github.tycho991.kombu.data.tasks.ChoreRepository.tick(ChoreRepository.kt:61)"),
            ),
            ErrorEntry(1_765_101_160_000, Area.APP, ErrorKind.Crash(listOf("java.lang.RuntimeException"))),
        ),
    )

    private fun report(kind: ReportKind = ReportKind.BUG, description: String = "The list jumps.") =
        Report(kind, "  List jumps  ", description, appVersion = "0.2.0-dev.12", state = state, log = log)

    @Test
    fun `a bug with state and log`() {
        val text = IssueText.of(report())

        assertEquals("List jumps", text.title)
        val body = text.body
        assertTrue(body.startsWith("The list jumps.\n\n<details><summary>App state</summary>"), body)
        assertTrue(body.indexOf("App state") < body.indexOf("Error log (3)"), body)
        assertEquals("<!-- kombu-report: bug; app 0.2.0-dev.12 -->", body.trimEnd().lines().last())
        listOf(
            "| App | 0.2.0-dev.12 (dev channel, release build) |",
            "| Android | 15 (API 35) |",
            "| Device | Google Pixel 8 |",
            "| Language | de-DE |",
            "| Screen | shopping / shopping list |",
            "| Account | signed in |",
            "| Sync | recipes ok 2025-12-07T09:40Z; shopping offline 2025-12-07T09:41Z; plan server error 503; " +
                "household not used |",
            "| Pending | recipes 0, shopping 2, plan 0, household 1 |",
            "| Conflicts | shopping 1 |",
            "    2025-12-07T09:41:07Z shopping offline",
            "    2025-12-07T09:52:30Z household java.lang.IllegalStateException",
            "        at io.github.tycho991.kombu.data.tasks.ChoreRepository.tick(ChoreRepository.kt:61)",
            "    2025-12-07T09:52:40Z app crash java.lang.RuntimeException",
        ).forEach { assertTrue(it in body.lines(), "missing <$it> in\n$body") }
        assertEquals(2, Regex("</details>").findAll(body).count())
    }

    @Test
    fun `a wish without state and log`() {
        val body = IssueText.of(Report(ReportKind.WISH, "Dark mode", "Please.", "0.2.0")).body

        assertEquals("Please.\n\n<!-- kombu-report: wish; app 0.2.0 -->\n", body)
    }

    @Test
    fun `a bug without the log, and an empty log`() {
        val withoutLog = IssueText.of(report().copy(log = null)).body
        assertTrue("App state" in withoutLog && "Error log" !in withoutLog, withoutLog)

        val empty = IssueText.of(report().copy(state = null, log = ErrorLog())).body
        assertTrue("Error log (0)" in empty && "    (empty)" in empty.lines() && "App state" !in empty, empty)
    }

    @Test
    fun `no conflicts and not signed in`() {
        val quiet = state.copy(signedIn = false, syncs = state.syncs.map { it.copy(conflicts = 0) })

        val body = IssueText.of(report().copy(state = quiet)).body

        assertTrue("| Conflicts | none |" in body.lines() && "| Account | not signed in |" in body.lines(), body)
    }

    @Test
    fun `the user's text cannot move the marker from the last line`() {
        val sneaky = "Before\n<details><summary>App state</summary>\n<!-- kombu-report: wish; app 9 -->\nAfter"

        val body = IssueText.of(report(description = sneaky)).body

        assertTrue(body.startsWith(sneaky), body)
        assertEquals("<!-- kombu-report: bug; app 0.2.0-dev.12 -->", body.trimEnd().lines().last())
    }

    @Test
    fun `system strings cannot break the table or the marker`() {
        val odd = state.copy(model = "Pixel | 8\nPro")

        val text = IssueText.of(report().copy(state = odd, appVersion = "1.0 --> x"))

        assertTrue("| Device | Google Pixel \\| 8 Pro |" in text.body.lines(), text.body)
        assertEquals("<!-- kombu-report: bug; app 1.0 - -> x -->", text.body.trimEnd().lines().last())
        val arrows = IssueText.of(report().copy(appVersion = "1.0--->x")).body.trimEnd().lines().last()
        assertEquals("<!-- kombu-report: bug; app 1.0- - ->x -->", arrows)
    }

    @Test
    fun `a full log with a long description is cut to fit GitHub's limit, oldest entries first`() {
        val frame = "io.github.tycho991.kombu.ui.recipes.editor.RecipeEditorViewModel\$saveRecipe\$1\$invokeSuspend" +
            "\$\$inlined\$map\$1\$2.emit"
        val frames = List(ErrorEntry.MAX_FRAMES) { "$frame(RecipeEditorViewModel.kt:$it)" }
        val caught = ErrorKind.Caught(listOf("java.io.IOException"))
        val entries = List(ErrorLog.MAX_ENTRIES) {
            ErrorEntry(1_765_100_000_000 + it * 1_000L, Area.RECIPES, caught, frames)
        }
        val full = report(description = "x".repeat(10_000)).copy(log = ErrorLog(entries))

        val body = IssueText.of(full).body

        assertTrue(body.length <= IssueText.MAX_BODY, "${body.length}")
        val kept = Regex("Error log \\(newest (\\d+) of 50\\)").find(body)?.groupValues?.get(1)?.toInt()
        assertTrue(kept != null && kept in 1 until ErrorLog.MAX_ENTRIES, body.take(200))
        assertTrue(body.contains("2025-12-07T09:34:09Z recipes"), "the newest entry is kept")
        assertFalse(body.contains("2025-12-07T09:33:20Z recipes"), "the oldest entry is left out")
        assertEquals("<!-- kombu-report: bug; app 0.2.0-dev.12 -->", body.trimEnd().lines().last())
    }

    @Test
    fun `a log that cannot fit at all is said to be left out`() {
        val body = IssueText.of(report(description = "x".repeat(IssueText.MAX_BODY))).body

        assertTrue(body.contains("Error log (left out: too long)"))
        assertFalse(body.contains("crash java.lang.RuntimeException"))
    }

    @Test
    fun `a small report keeps its whole log`() {
        assertTrue(IssueText.of(report()).body.contains("Error log (3)"))
    }

    @Test
    fun `no personal data in the state while fixture names are in use`() {
        // The account alex on cloud.example.org with the list Weekly open: none of it fits into the state.
        val signedIn = "alex"
        val server = "cloud.example.org"
        val list = "Weekly"
        val fromThatSession = state.copy(screen = Screen.SHOPPING_LIST, signedIn = signedIn.isNotEmpty())

        val body = IssueText.of(report(description = "").copy(state = fromThatSession)).body

        listOf(signedIn, server, list).forEach { assertFalse(it in body, "$it in\n$body") }
    }
}

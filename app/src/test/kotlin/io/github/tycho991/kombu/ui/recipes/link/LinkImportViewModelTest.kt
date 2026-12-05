package io.github.tycho991.kombu.ui.recipes.link

import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import io.github.tycho991.kombu.ui.MainDispatcherRule
import io.github.tycho991.kombu.ui.TestApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 3.2 of recipe-from-link: every way loading a page can fail (spec "Page without a readable recipe"). */
@RunWith(RobolectricTestRunner::class)
class LinkImportViewModelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() {
        app.close()
    }

    private suspend fun failureFor(page: PageResult, online: Boolean = true, onlineAfterwards: Boolean = online) =
        app.links.let { links ->
            links.online = online
            links.page = page
            val linksThatGoOffline = object : LinkImports by links {
                private var asked = 0

                override fun isOnline(): Boolean = if (asked++ == 0) online else onlineAfterwards
            }
            main.track(LinkImportViewModel("https://example.org/rezept", linksThatGoOffline, app.recipes, app.sync))
                .state.first { it.failure != null }
        }

    @Test
    fun eachPageResultHasItsReason() = runTest {
        assertEquals(LinkFailure.NOT_LOADED, failureFor(PageResult.HttpError(403)).failure)
        assertEquals(LinkFailure.NOT_LOADED, failureFor(PageResult.Unreachable).failure)
        assertEquals(LinkFailure.NOT_LOADED, failureFor(PageResult.Timeout).failure)
        assertEquals(LinkFailure.NOT_HTML, failureFor(PageResult.NotHtml).failure)
        assertEquals(LinkFailure.TOO_LARGE, failureFor(PageResult.TooLarge).failure)
        val emptyPage = PageResult.Page("<html></html>", "https://example.org/")
        assertEquals(LinkFailure.NO_RECIPE, failureFor(emptyPage).failure)
    }

    @Test
    fun aPageThatFailsWhileTheDeviceGoesOfflineCountsAsOffline() = runTest {
        val state = failureFor(PageResult.Unreachable, online = true, onlineAfterwards = false)

        assertEquals(LinkFailure.OFFLINE, state.failure)
        assertFalse(state.cookbookOffered)
    }

    @Test
    fun cookbookIsOfferedAfterEveryOnlineFailure() = runTest {
        assertTrue(failureFor(PageResult.NotHtml).cookbookOffered)
        assertFalse(failureFor(PageResult.NotHtml, online = false).cookbookOffered)
    }

    @Test
    fun theHostIsNamedWithoutWww() {
        assertEquals("example.org", LinkDraft.hostOf("https://www.example.org/rezept"))
        assertEquals("kein link", LinkDraft.hostOf("kein link"))
        assertEquals("ftp://example.org/x", LinkDraft.hostOf("ftp://example.org/x"))
        assertEquals("mein_blog.example.org", LinkDraft.hostOf("https://mein_blog.example.org/suppe"))
        assertEquals("example.org", LinkDraft.hostOf("https://example.org/suche?tags[]=suppe"))
        assertEquals("bücher.example", LinkDraft.hostOf("https://www.bücher.example/rezept"))
    }

    @Test
    fun importingWithCookbookIsIgnoredWhileNotOffered() = runTest {
        app.links.pageAnswer = CompletableDeferred()
        val model = main.track(LinkImportViewModel("https://example.org/r", app.links, app.recipes, app.sync))

        model.importWithCookbook()

        assertEquals(emptyList<String>(), app.links.imported)
        assertTrue(model.state.value.loading)
    }

    @Test
    fun whileWaitingASyncIsAskedForAgainWhenOneEndsWithoutTheRecipe() = runBlocking {
        // Not runTest: its virtual time would let the view model's wait for the recipe run out at once.
        app.links.cookbook = NextcloudResult.Success(ImportOutcome.Imported("79"))
        val model = main.track(LinkImportViewModel("https://example.org/r", app.links, app.recipes, app.sync))
        model.state.first { it.cookbookOffered }
        model.importWithCookbook()
        model.state.first { it.cookbook == CookbookStep.Waiting }
        app.sync.running.value = true
        val asked = requests()

        app.sync.running.value = false

        realTime { requests() > asked }
        app.insert("""{"name":"Linsensuppe"}""", remoteId = "79")
        val result = model.state.first { it.result != null }.result
        assertTrue(result is LinkImportResult.Recipe)
    }

    private fun requests() = app.sync.calls.count { it == "syncAfterServerChange" }

    /** Waits in real time until [condition] holds, while the view model's flows go on. */
    private suspend fun realTime(condition: () -> Boolean) = withContext(Dispatchers.Default) {
        withTimeout(WAIT_MILLIS) {
            while (!condition()) delay(POLL_MILLIS)
        }
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
        const val POLL_MILLIS = 10L
    }
}

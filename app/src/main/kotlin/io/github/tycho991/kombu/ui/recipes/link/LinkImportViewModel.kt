package io.github.tycho991.kombu.ui.recipes.link

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tycho991.kombu.cookbookclient.ImportOutcome
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import io.github.tycho991.kombu.recipeimport.PageResult
import io.github.tycho991.kombu.recipeimport.RecipePage
import io.github.tycho991.kombu.sync.SyncControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Why Kombu could not read a recipe from the page (spec recipe-import "Page without a readable recipe"). */
enum class LinkFailure {
    /** The page loaded but has no JSON-LD recipe. */
    NO_RECIPE,

    /** The page could not be loaded: an error status, an unreachable server or a timeout. */
    NOT_LOADED,

    /** The link is not a web page. */
    NOT_HTML,

    /** The page is larger than the download allows. */
    TOO_LARGE,

    /** The device is offline; Cookbook cannot be asked either. */
    OFFLINE,
}

/** Where the import through Cookbook stands (design D5 of recipe-from-link). */
sealed interface CookbookStep {
    /** Cookbook is importing the page. */
    data object Importing : CookbookStep

    /** Cookbook stored the recipe; Kombu syncs and waits for it. */
    data object Waiting : CookbookStep

    /** Cookbook already has a recipe of that name and changed nothing. */
    data object Exists : CookbookStep

    /** Cookbook could not import the page and stored nothing; [message] is its reason, if any. */
    data class Refused(val message: String?) : CookbookStep

    /** Cookbook could not be asked, for the reason [error]; the user may try again. */
    data class Failed(val error: NextcloudError) : CookbookStep
}

/** Where the link import leads when it is done. */
sealed interface LinkImportResult {
    /** The page's recipe opens in the editor with [draft], encoded by [LinkDraft.encode]. */
    data class Editor(val draft: String) : LinkImportResult

    /** Cookbook's recipe arrived; its recipe view with [localId] opens. */
    data class Recipe(val localId: Long) : LinkImportResult

    /** Cookbook stored the recipe, but it did not arrive in time; it will appear after the next sync. */
    data object StoredForNextSync : LinkImportResult
}

/** The state of the link import screen. */
data class LinkImportUiState(
    /** The page's host, which the screen names. */
    val host: String,
    val failure: LinkFailure? = null,
    val cookbook: CookbookStep? = null,
    /** Set when the import is done; the screen then leaves. */
    val result: LinkImportResult? = null,
) {
    /** Whether the page is still loading. */
    val loading: Boolean get() = failure == null && result == null

    /** Whether the import through Cookbook is offered: after a failure, online, and not already answered. */
    val cookbookOffered: Boolean
        get() = failure != null &&
            failure != LinkFailure.OFFLINE &&
            (cookbook == null || cookbook is CookbookStep.Failed)
}

/**
 * The link import of [url] (design D4 and D5 of recipe-from-link): it loads the page and reads its recipe, which then
 * opens in the editor; when that fails, it says why and offers the import through Cookbook, which syncs and waits up
 * to [LinkImports.recipeWait] for the stored recipe.
 */
class LinkImportViewModel(
    private val url: String,
    private val links: LinkImports,
    private val recipes: RecipeRepository,
    private val sync: SyncControl,
) : ViewModel() {
    private val mutableState = MutableStateFlow(LinkImportUiState(host = LinkDraft.hostOf(url)))

    /** The state of the screen. */
    val state: StateFlow<LinkImportUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    /** Asks Cookbook to import the link, when that is offered. */
    fun importWithCookbook() {
        if (!state.value.cookbookOffered) return
        mutableState.update { it.copy(cookbook = CookbookStep.Importing) }
        viewModelScope.launch {
            when (val answer = links.importWithCookbook(url)) {
                is NextcloudResult.Failure -> step(CookbookStep.Failed(answer.error))

                is NextcloudResult.Success -> when (val outcome = answer.value) {
                    is ImportOutcome.Imported -> awaitRecipe(outcome.remoteId)
                    ImportOutcome.Exists -> step(CookbookStep.Exists)
                    is ImportOutcome.Refused -> step(CookbookStep.Refused(outcome.message))
                }
            }
        }
    }

    private suspend fun load() {
        if (!links.isOnline()) return fail(LinkFailure.OFFLINE)
        when (val page = links.load(url)) {
            is PageResult.Page -> {
                val draft = withContext(Dispatchers.Default) {
                    RecipePage.read(page.html, page.url)?.let { LinkDraft.of(it, page.url).encode() }
                }
                if (draft == null) fail(LinkFailure.NO_RECIPE) else finish(LinkImportResult.Editor(draft))
            }

            is PageResult.HttpError, PageResult.Unreachable, PageResult.Timeout ->
                fail(if (links.isOnline()) LinkFailure.NOT_LOADED else LinkFailure.OFFLINE)

            PageResult.NotHtml -> fail(LinkFailure.NOT_HTML)

            PageResult.TooLarge -> fail(LinkFailure.TOO_LARGE)
        }
    }

    /**
     * Waits up to [LinkImports.recipeWait] for the recipe Cookbook stored to arrive by sync. When no sync runs and the
     * recipe has not arrived, a sync is asked for once more: the first request may have been dropped for a sync that
     * had listed the server's recipes before the import (design D4). Only once, so that failing syncs do not repeat.
     */
    private suspend fun awaitRecipe(remoteId: String) {
        step(CookbookStep.Waiting)
        sync.syncAfterServerChange()
        val again = SyncAgain()
        val localId = withTimeoutOrNull(links.recipeWait) {
            combine(recipes.localIdOf(remoteId), sync.running, ::Pair)
                .onEach { (localId, running) ->
                    if (again.needed(arrived = localId != null, running = running)) sync.syncAfterServerChange()
                }
                .mapNotNull { (localId, _) -> localId }
                .first()
        }
        finish(localId?.let(LinkImportResult::Recipe) ?: LinkImportResult.StoredForNextSync)
    }

    private fun fail(failure: LinkFailure) = mutableState.update { it.copy(failure = failure) }

    private fun step(step: CookbookStep) = mutableState.update { it.copy(cookbook = step) }

    private fun finish(result: LinkImportResult) = mutableState.update { it.copy(result = result) }
}

/**
 * When to ask for a sync once more while waiting for a recipe Cookbook imported (design D4): the first time no sync
 * runs and the recipe has not arrived, which is also the case when the sync that dropped the first request ended
 * before the wait began; and only once, so that failing syncs are not repeated without end. A request while the first
 * one is still queued is merged with it.
 */
internal class SyncAgain {
    private var asked = false

    /** Whether to ask for a sync now, given whether the recipe has [arrived] and whether a sync is [running]. */
    fun needed(arrived: Boolean, running: Boolean): Boolean {
        val ask = !running && !arrived && !asked
        if (ask) asked = true
        return ask
    }
}

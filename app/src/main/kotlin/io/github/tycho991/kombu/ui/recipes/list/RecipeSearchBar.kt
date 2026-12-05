package io.github.tycho991.kombu.ui.recipes.list

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.recipeimport.SharedLink
import io.github.tycho991.kombu.ui.BottomInputBar
import io.github.tycho991.kombu.ui.ComingFunction
import io.github.tycho991.kombu.ui.FieldAction
import io.github.tycho991.kombu.ui.InputField
import io.github.tycho991.kombu.ui.InputSuggestions
import io.github.tycho991.kombu.ui.TextAction
import io.github.tycho991.kombu.ui.recipes.link.LinkDraft
import io.github.tycho991.kombu.ui.rememberComingNotice
import io.github.tycho991.kombu.ui.rememberFieldNotice

/** A row above the search field: a recipe suggestion, or the offer to get the recipe from the [Link]'s address. */
private sealed interface SearchRow {
    data class Recipe(val suggestion: RecipeSuggestion) : SearchRow

    data class Link(val url: String) : SearchRow
}

/**
 * The search field above the area bar and the keyboard, with the [suggestions] directly above it while it is focused
 * (spec "Search field at the bottom", "Recipe suggestions"). It is the shared bottom bar with the search symbol, the
 * clear button, the link symbol, and the symbols for a recipe from a photo and voice input, whose notice shows in
 * [snackbars] (design D1 of unified-input-bar). A tapped suggestion opens its recipe and leaves the field, so the list
 * is gone when the user comes back; the search text stays. While the text is the single link [linkOffer], one row
 * offers to get its recipe instead of the suggestions (spec "Link in the search field"); the link symbol puts a link
 * from the clipboard into the field (spec input-bar "Link symbol").
 */
@Composable
internal fun SearchBar(
    text: String,
    suggestions: List<RecipeSuggestion>,
    linkOffer: String?,
    actions: RecipeListActions,
    snackbars: SnackbarHostState,
) {
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val showNotice = rememberFieldNotice(snackbars)
    val pasteHint = stringResource(R.string.recipes_link_hint)
    val offerName = stringResource(R.string.recipes_link_offer)
    BottomInputBar(
        text = text,
        onText = actions.onSearch,
        field = InputField(
            hint = stringResource(R.string.recipes_search),
            leading = R.drawable.ic_search,
            textAction = TextAction(R.drawable.ic_close, stringResource(R.string.recipes_search_clear)) {
                actions.onSearch("")
            },
            coming = listOf(ComingFunction.RECIPE_PHOTO, ComingFunction.VOICE),
            onSubmit = { focus.clearFocus() },
            actions = listOf(
                FieldAction(R.drawable.ic_link, stringResource(R.string.input_recipe_link)) {
                    val link = clipboardText(context)?.let(SharedLink::alone)
                    if (link != null) actions.onSearch(link) else showNotice(pasteHint)
                },
            ),
        ),
        suggestions = InputSuggestions(
            rows = linkOffer?.let { listOf(SearchRow.Link(it)) } ?: suggestions.map(SearchRow::Recipe),
            label = stringResource(R.string.recipes_suggestions),
            key = { row ->
                when (row) {
                    is SearchRow.Recipe -> row.suggestion.localId
                    is SearchRow.Link -> LINK_ROW_KEY
                }
            },
            name = { row ->
                when (row) {
                    is SearchRow.Recipe -> row.suggestion.name
                    is SearchRow.Link -> offerName
                }
            },
            leading = { row -> SearchRowSymbol(row) },
            onChoose = { row ->
                focus.clearFocus()
                when (row) {
                    is SearchRow.Recipe -> actions.onOpenRecipe(row.suggestion.localId)
                    is SearchRow.Link -> actions.onImportLink(row.url)
                }
            },
        ),
        onComing = rememberComingNotice(snackbars),
    )
}

private const val LINK_ROW_KEY = "link"

@Composable
private fun SearchRowSymbol(row: SearchRow) {
    when (row) {
        is SearchRow.Recipe -> Icon(painterResource(R.drawable.ic_restaurant), contentDescription = null)

        is SearchRow.Link -> Icon(
            painterResource(R.drawable.ic_link),
            contentDescription = stringResource(R.string.recipes_link_offer_description, LinkDraft.hostOf(row.url)),
        )
    }
}

/** The text of the clipboard's first item, read only when the user asks for it; `null` when it holds nothing. */
private fun clipboardText(context: Context): String? = context.getSystemService(ClipboardManager::class.java)
    ?.primaryClip
    ?.takeIf { it.itemCount > 0 }
    ?.getItemAt(0)
    ?.coerceToText(context)
    ?.toString()

package io.github.tycho991.kombu.ui.shopping

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.ui.BottomInputBar
import io.github.tycho991.kombu.ui.ComingFunction
import io.github.tycho991.kombu.ui.InputField
import io.github.tycho991.kombu.ui.InputSuggestions
import io.github.tycho991.kombu.ui.TextAction

/**
 * The input field that adds items, at the bottom of the screen above the area bar and the keyboard, with the
 * [suggestions] directly above it while it is focused (design D2 and D3 of thumb-reach-layout, specs "Input field at
 * the bottom" and "Suggestions above the field"); it stays ready for the next item (spec "Adding an item"). It is the
 * shared bottom bar with the add symbol and the add button, and the microphone, whose notice [onComing] shows (design
 * D1 of unified-input-bar). Each suggestion shows the symbol of its category in [order]. [onAdd] gets the text and the
 * chosen suggestion, and [onInput] the text and the focus whenever one of them changes.
 */
@Composable
internal fun AddItemBar(
    suggestions: List<ItemSuggestion>,
    order: GroupOrder?,
    onAdd: (String, String?) -> Boolean,
    onInput: (String, Boolean) -> Unit,
    onComing: (ComingFunction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val update = { newText: String, newFocused: Boolean ->
        text = newText
        focused = newFocused
        onInput(newText, newFocused)
    }
    val submit = { if (onAdd(text, null) || text.isBlank()) update("", focused) }
    BottomInputBar(
        text = text,
        onText = { update(it, focused) },
        field = InputField(
            hint = stringResource(R.string.shopping_add_hint),
            leading = R.drawable.ic_add,
            textAction = TextAction(R.drawable.ic_arrow_upward, stringResource(R.string.shopping_add), submit),
            coming = listOf(ComingFunction.VOICE),
            onSubmit = submit,
        ),
        suggestions = InputSuggestions(
            rows = suggestions,
            label = stringResource(R.string.shopping_suggestions),
            key = { it.name },
            name = { it.name },
            leading = { CategoryBadge(categoryLook(it.category, order), it.category, done = false) },
            onChoose = { suggestion -> if (onAdd(text, suggestion.name)) update("", focused) },
        ),
        onComing = onComing,
        modifier = modifier,
        onFocus = { update(text, it) },
    )
}

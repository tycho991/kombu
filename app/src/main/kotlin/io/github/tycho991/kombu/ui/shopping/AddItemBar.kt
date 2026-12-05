package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.ui.ClearFocusWhenKeyboardCloses
import io.github.tycho991.kombu.ui.SuggestionList

/**
 * The input field that adds items, at the bottom of the screen above the area bar and the keyboard, with the
 * [suggestions] directly above it while it is focused (design D2 and D3 of thumb-reach-layout, specs "Input field at
 * the bottom" and "Suggestions above the field"); it stays ready for the next item (spec "Adding an item"). Each
 * suggestion shows the symbol of its category in [order]. [onAdd] gets the text and the chosen suggestion, and
 * [onInput] the text and the focus whenever one of them changes.
 */
@Composable
internal fun AddItemBar(
    suggestions: List<ItemSuggestion>,
    order: GroupOrder?,
    onAdd: (String, String?) -> Boolean,
    onInput: (String, Boolean) -> Unit,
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
    ClearFocusWhenKeyboardCloses()
    // Only the keyboard's part above the area bar: the screen's padding already holds the bar (design D2).
    Column(modifier.fillMaxWidth().imePadding()) {
        SuggestionList(
            rows = suggestions,
            label = stringResource(R.string.shopping_suggestions),
            key = { it.name },
            name = { it.name },
            leading = { CategoryBadge(categoryLook(it.category, order), it.category, done = false) },
            onChoose = { suggestion -> if (onAdd(text, suggestion.name)) update("", focused) },
        )
        AddItemField(
            text = text,
            onText = { update(it, focused) },
            onFocus = { if (it != focused) update(text, it) },
            onSubmit = submit,
        )
    }
}

/**
 * The field itself, search-style (design D6 of shopping-list-layout): filled and fully rounded, with an add symbol
 * at the start and, once something is typed, the add button at the end.
 */
@Composable
private fun AddItemField(text: String, onText: (String) -> Unit, onFocus: (Boolean) -> Unit, onSubmit: () -> Unit) {
    TextField(
        value = text,
        onValueChange = onText,
        placeholder = { Text(stringResource(R.string.shopping_add_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        trailingIcon = {
            if (text.isNotBlank()) {
                IconButton(onClick = onSubmit) {
                    Icon(painterResource(R.drawable.ic_arrow_upward), stringResource(R.string.shopping_add))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .onFocusChanged { onFocus(it.isFocused) },
    )
}

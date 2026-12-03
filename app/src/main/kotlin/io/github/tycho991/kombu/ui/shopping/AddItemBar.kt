package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/**
 * The input field that adds items, at the top of the list below the title, with the suggestions below it (design D6
 * of shopping-list-layout); it stays ready for the next item (spec "Adding items"). While it is focused, the row of
 * [suggestions] offers names to add with a tap (design D8 of shopping-suggestions). [onAdd] gets the text and the
 * chosen suggestion, and [onInput] the text and the focus whenever one of them changes.
 */
@Composable
internal fun AddItemBar(
    suggestions: List<String>,
    onAdd: (String, String?) -> Boolean,
    onInput: (String, Boolean) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val update = { newText: String, newFocused: Boolean ->
        text = newText
        focused = newFocused
        onInput(newText, newFocused)
    }
    val submit = { if (onAdd(text, null) || text.isBlank()) update("", focused) }
    Column(Modifier.fillMaxWidth()) {
        AddItemField(
            text = text,
            onText = { update(it, focused) },
            onFocus = { if (it != focused) update(text, it) },
            onSubmit = submit,
        )
        if (suggestions.isNotEmpty()) {
            SuggestionRow(suggestions) { suggestion -> if (onAdd(text, suggestion)) update("", focused) }
        }
    }
}

/**
 * The field itself, search-style (design D6): filled and fully rounded, with an add symbol at the start and, once
 * something is typed, the add button at the end.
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
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .onFocusChanged { onFocus(it.isFocused) },
    )
}

/** The suggestions as a horizontal row of chips, between the field and the items (design D6). */
@Composable
private fun SuggestionRow(suggestions: List<String>, onChoose: (String) -> Unit) {
    val description = stringResource(R.string.shopping_suggestions)
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(suggestions, key = { it }) { suggestion ->
            SuggestionChip(onClick = { onChoose(suggestion) }, label = { Text(suggestion) })
        }
    }
}

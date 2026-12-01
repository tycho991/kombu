package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/**
 * The input field that adds items; it stays ready for the next one (spec "Adding items"). While it is focused, a row
 * of [suggestions] above it offers names to add with a tap (design D8 of shopping-suggestions). [onAdd] gets the
 * text and the chosen suggestion, and [onInput] the text and the focus whenever one of them changes.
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
    Surface(tonalElevation = 3.dp, modifier = Modifier.imePadding()) {
        Column(Modifier.fillMaxWidth()) {
            if (suggestions.isNotEmpty()) {
                SuggestionRow(suggestions) { suggestion -> if (onAdd(text, suggestion)) update("", focused) }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { update(it, focused) },
                    placeholder = { Text(stringResource(R.string.shopping_add_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { if (it.isFocused != focused) update(text, it.isFocused) },
                )
                IconButton(onClick = submit, enabled = text.isNotBlank()) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.shopping_add))
                }
            }
        }
    }
}

/** The suggestions as a horizontal row of chips, in thumb reach above the field (design D8). */
@Composable
private fun SuggestionRow(suggestions: List<String>, onChoose: (String) -> Unit) {
    val description = stringResource(R.string.shopping_suggestions)
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(suggestions, key = { it }) { suggestion ->
            SuggestionChip(onClick = { onChoose(suggestion) }, label = { Text(suggestion) })
        }
    }
}

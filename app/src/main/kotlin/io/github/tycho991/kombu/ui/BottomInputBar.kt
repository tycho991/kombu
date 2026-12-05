package io.github.tycho991.kombu.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R
import kotlinx.coroutines.launch

/** The space at the sides of the field. */
private val SidePadding = 16.dp

/** The space above and below the field. */
private val EdgePadding = 8.dp

/**
 * A function the bottom bar shows a symbol for before it exists, with its name for screen readers and the notice
 * (design D2 of unified-input-bar, spec input-bar "Symbols of coming functions"). When a function is built, its
 * change removes it from the bars' lists and gives the bar a real action instead.
 */
enum class ComingFunction(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    VOICE(R.string.input_voice, R.drawable.ic_mic),
    RECIPE_PHOTO(R.string.input_recipe_photo, R.drawable.ic_photo_camera),
}

/**
 * A symbol at the end of the empty field for a function that works, with its [label] for screen readers (design D7 of
 * recipe-from-link). A tap calls [onClick] and then focuses the field.
 */
data class FieldAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/** The button at the end of the field while it holds text, such as adding or clearing, with its [label]. */
data class TextAction(@param:DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * What an area puts into its bottom field: the [hint] while it is empty, the [leading] symbol, the [textAction] while
 * it holds text, the working [actions] and then the [coming] functions while it is empty, and what the keyboard's done
 * key does ([onSubmit]).
 */
data class InputField(
    val hint: String,
    @param:DrawableRes val leading: Int,
    val textAction: TextAction?,
    val coming: List<ComingFunction>,
    val onSubmit: () -> Unit = {},
    val actions: List<FieldAction> = emptyList(),
)

/**
 * The suggestions above the field: the [rows], the list's [label] for screen readers, and per row its [key], [name]
 * and [leading] symbol; [onChoose] gets the tapped row.
 */
class InputSuggestions<T>(
    val rows: List<T>,
    val label: String,
    val key: (T) -> Any,
    val name: (T) -> String,
    val leading: @Composable (T) -> Unit,
    val onChoose: (T) -> Unit,
)

/**
 * The input bar at the bottom of an area, above the area bar and the keyboard, the same in every area (design D1 of
 * unified-input-bar, spec input-bar "Same input bar in every area"): a filled, fully rounded field without an
 * underline, with the [field]'s symbol, hint and actions, and the [suggestions] directly above it while it is focused.
 * A tap on a coming function's symbol calls [onComing] and leaves the text as it is. [onFocus] hears every change of
 * the focus; closing the keyboard leaves the field.
 */
@Composable
internal fun <T> BottomInputBar(
    text: String,
    onText: (String) -> Unit,
    field: InputField,
    suggestions: InputSuggestions<T>,
    onComing: (ComingFunction) -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    ClearFocusWhenKeyboardCloses()
    // Only the keyboard's part above the area bar: the screen's padding already holds the bar (design D2 of
    // thumb-reach-layout).
    Column(modifier.fillMaxWidth().imePadding()) {
        SuggestionList(
            rows = if (focused) suggestions.rows else emptyList(),
            label = suggestions.label,
            key = suggestions.key,
            name = suggestions.name,
            leading = suggestions.leading,
            onChoose = suggestions.onChoose,
        )
        TextField(
            value = text,
            onValueChange = onText,
            placeholder = { Text(field.hint) },
            leadingIcon = { Icon(painterResource(field.leading), contentDescription = null) },
            trailingIcon = { FieldActions(text, field, onComing, onFocusField = focusRequester::requestFocus) },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { field.onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SidePadding, vertical = EdgePadding)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        onFocus(it.isFocused)
                    }
                },
        )
    }
}

/**
 * The end of the field: the text action while there is text, otherwise the working actions and the coming functions,
 * so that typed text keeps its room (design D3 of unified-input-bar, scenario "Typing makes room"). A working action
 * focuses the field with [onFocusField] after it ran.
 */
@Composable
private fun FieldActions(
    text: String,
    field: InputField,
    onComing: (ComingFunction) -> Unit,
    onFocusField: () -> Unit,
) {
    val action = field.textAction
    when {
        text.isNotEmpty() && action != null -> IconButton(onClick = action.onClick) {
            Icon(painterResource(action.icon), action.label)
        }

        text.isEmpty() && (field.actions.isNotEmpty() || field.coming.isNotEmpty()) -> Row {
            field.actions.forEach { working ->
                IconButton(
                    onClick = {
                        working.onClick()
                        onFocusField()
                    },
                ) {
                    Icon(painterResource(working.icon), working.label)
                }
            }
            field.coming.forEach { function ->
                IconButton(onClick = { onComing(function) }) {
                    Icon(painterResource(function.icon), stringResource(function.label))
                }
            }
        }
    }
}

/**
 * Shows in [snackbars] that a coming function is not built yet, by its name (spec input-bar "Notice for a function
 * that is not built yet"). A shown message without an action gives way to the new one; one that offers to undo or
 * to show something stays, and the notice waits for it, so that a tap never takes the offer away (review of
 * unified-input-bar).
 */
@Composable
internal fun rememberComingNotice(snackbars: SnackbarHostState): (ComingFunction) -> Unit {
    val show = rememberFieldNotice(snackbars)
    val messages = ComingFunction.entries.associateWith {
        stringResource(R.string.input_coming_soon, stringResource(it.label))
    }
    return { function -> show(messages.getValue(function)) }
}

/**
 * Shows a short notice of the bottom field in [snackbars], such as a hint after a tap on one of its symbols. It gives
 * way to a shown message without an action, and waits for one that offers to undo or to show something.
 */
@Composable
internal fun rememberFieldNotice(snackbars: SnackbarHostState): (String) -> Unit {
    val scope = rememberCoroutineScope()
    return { message ->
        scope.launch {
            snackbars.currentSnackbarData?.takeIf { it.visuals.actionLabel == null }?.dismiss()
            snackbars.showSnackbar(message)
        }
    }
}

/**
 * The app's own messages, such as the one after an update. On an area's root they are shown by the area's
 * [AreaSnackbarHost], above its bottom bar: the app's host sits directly above the area bar and would cover the field
 * (found on the Pixel in the device check of unified-input-bar). Null outside the signed-in screens.
 */
internal val LocalAppSnackbars = staticCompositionLocalOf<SnackbarHostState?> { null }

/**
 * The snackbar host of an area's root: the area's own messages from [snackbars] and, above them, the app's. Each
 * keeps its own queue, so that a message offering to undo never waits behind the app's message (review of the device
 * check fixes).
 */
@Composable
internal fun AreaSnackbarHost(snackbars: SnackbarHostState) {
    Column {
        LocalAppSnackbars.current?.let { SnackbarHost(it) }
        SnackbarHost(snackbars)
    }
}

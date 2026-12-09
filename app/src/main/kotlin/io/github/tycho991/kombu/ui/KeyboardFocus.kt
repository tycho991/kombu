package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Clears the focus when the keyboard closes, that is when [imeVisible] turns from `true` to `false`. A text field
 * keeps its focus when the user closes the keyboard, and so would its suggestions; this lets them go (specs
 * "Suggestions above the field", scenario "Leaving the field", and "Recipe suggestions").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClearFocusWhenKeyboardCloses(imeVisible: Boolean = WindowInsets.isImeVisible) {
    val focus = LocalFocusManager.current
    var wasVisible by remember { mutableStateOf(imeVisible) }
    LaunchedEffect(imeVisible) {
        if (wasVisible && !imeVisible) focus.clearFocus()
        wasVisible = imeVisible
    }
}

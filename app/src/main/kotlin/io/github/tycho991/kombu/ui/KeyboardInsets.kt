package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable

/**
 * A Scaffold's usual content insets plus the keyboard, for screens with text fields in their scrolling content. The
 * activity resizes for the keyboard instead of panning (adjustResize), so a screen that does not make room for the
 * keyboard itself would let it cover the field being typed in.
 */
internal val ScaffoldInsetsWithKeyboard: WindowInsets
    @Composable get() = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime)

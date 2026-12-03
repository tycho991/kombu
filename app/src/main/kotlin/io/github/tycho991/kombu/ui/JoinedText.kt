package io.github.tycho991.kombu.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R

/**
 * [parts] in one line, joined by the separator [separator] of the app language: by default the middle dot between
 * short facts such as markers and keywords, or [R.string.list_separator_comma] within a sentence. The separator is
 * a string resource, so it is never text in code (R5).
 */
@Composable
internal fun joined(parts: List<String>, @StringRes separator: Int = R.string.list_separator): String =
    parts.joinToString(stringResource(separator))

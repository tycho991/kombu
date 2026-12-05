package io.github.tycho991.kombu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One row high: a one-line list item. */
private val ROW_HEIGHT = 56.dp

/** At most four and a half rows, so that a cut-off row shows that the list scrolls (design D3). */
private val MAX_HEIGHT = ROW_HEIGHT * 4.5f

/**
 * The suggestions directly above a field at the bottom of a screen, one [name] per row with a [leading] symbol
 * (design D3 of thumb-reach-layout, specs "Suggestions above the field" and "Recipe suggestions"). A divider on top
 * attaches it to the field below. Screen readers hear [label] for the list. Shows nothing when [rows] is empty.
 */
@Composable
internal fun <T> SuggestionList(
    rows: List<T>,
    label: String,
    key: (T) -> Any,
    name: (T) -> String,
    leading: @Composable (T) -> Unit,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = MAX_HEIGHT).semantics { contentDescription = label }) {
            items(rows, key = key) { row ->
                ListItem(
                    headlineContent = { Text(name(row), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { leading(row) },
                    modifier = Modifier.clickable { onChoose(row) },
                )
            }
        }
    }
}

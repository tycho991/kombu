package io.github.tycho991.kombu.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/** How much a done item's badge shows (design D2 of shopping-list-layout). */
private const val DONE_ALPHA = 0.38f

/** Surfaces darker than this are a dark theme. */
private const val HALF = 0.5f

/**
 * The 36 dp circle at the start of an item's row (design D2 and D4 of shopping-list-layout): the symbol of a catalog
 * group, the first letter of another category, or the neutral symbol, dimmed for a [done] item. Screen readers hear
 * [category], or that the item has none.
 */
@Composable
internal fun CategoryBadge(look: CategoryLook, category: String?, done: Boolean, modifier: Modifier = Modifier) {
    val description = category?.trim()?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.shopping_no_category)
    val (background, content) = when (look) {
        is CategoryLook.Group -> CategoryColors.groups.getValue(look.group).second to CategoryColors.content

        is CategoryLook.Letter -> CategoryColors.letterPalette[look.colorIndex] to CategoryColors.content

        // Swapped in the dark theme, where the light circle would glare (task 3.3 of shopping-list-layout).
        CategoryLook.None -> if (MaterialTheme.colorScheme.surface.luminance() < HALF) {
            CategoryColors.noneContent to CategoryColors.noneBackground
        } else {
            CategoryColors.noneBackground to CategoryColors.noneContent
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(36.dp)
            .alpha(if (done) DONE_ALPHA else 1f)
            .background(background, CircleShape)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        when (look) {
            is CategoryLook.Group -> Icon(
                painterResource(CategoryColors.groups.getValue(look.group).first),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp),
            )

            is CategoryLook.Letter -> Text(
                look.letter,
                color = content,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )

            CategoryLook.None -> Icon(
                painterResource(CategoryColors.noneSymbol),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

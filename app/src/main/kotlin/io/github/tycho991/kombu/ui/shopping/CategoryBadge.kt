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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/** How much a done item's badge shows (design D2 of shopping-list-layout). */
private const val DONE_ALPHA = 0.38f

/** Surfaces darker than this are a dark theme. */
private const val HALF = 0.5f

/** The size of the badge in a row of the list. */
private val BADGE_SIZE = 36.dp

/** How much of the badge the symbol fills: 20 dp of 36 dp. */
private const val SYMBOL_SHARE = 20f / 36f

/**
 * The circle at the start of an item's row, 36 dp unless [size] says otherwise, as in the category grid of the item
 * details (design D2 and D4 of shopping-list-layout, design D5 of item-details-redesign): the symbol of a catalog
 * group, the first letter of another category, or the neutral symbol, dimmed for a [done] item. Screen readers hear
 * [category], or that the item has none.
 */
@Composable
internal fun CategoryBadge(
    look: CategoryLook,
    category: String?,
    done: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = BADGE_SIZE,
) {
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
            .size(size)
            .alpha(if (done) DONE_ALPHA else 1f)
            .background(background, CircleShape)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        when (look) {
            is CategoryLook.Group -> Icon(
                painterResource(CategoryColors.groups.getValue(look.group).first),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(size * SYMBOL_SHARE),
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
                modifier = Modifier.size(size * SYMBOL_SHARE),
            )
        }
    }
}

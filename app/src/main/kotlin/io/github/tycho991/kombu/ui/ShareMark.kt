package io.github.tycho991.kombu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tycho991.kombu.R

/**
 * The share symbol of a list or calendar (spec sharing, design D5 of shared-list-names): a small "group" symbol when
 * another account shares it with the user ([owned] is `false`) or when the user shares it ([sharedByMe]), and nothing
 * otherwise. Screen readers announce who shares it, by [ownerName] when the server reported it.
 */
@Composable
internal fun ShareMark(owned: Boolean, ownerName: String?, sharedByMe: Boolean, modifier: Modifier = Modifier) {
    val description = when {
        !owned -> ownerName?.let { stringResource(R.string.share_by_owner, it) }
            ?: stringResource(R.string.share_by_other)

        sharedByMe -> stringResource(R.string.share_by_you)

        else -> return
    }
    Icon(
        painterResource(R.drawable.ic_group),
        contentDescription = description,
        modifier = modifier.size(SIZE.dp),
        tint = LocalContentColor.current,
    )
}

/**
 * The [name] of a list or calendar followed by its [ShareMark]. A long name is cut so that the symbol stays visible.
 * The row takes no touch target of its own, so a title that opens a menu stays one target.
 */
@Composable
internal fun SharedName(
    name: String,
    owned: Boolean,
    ownerName: String?,
    sharedByMe: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GAP.dp),
    ) {
        Text(name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
        ShareMark(owned, ownerName, sharedByMe)
    }
}

private const val SIZE = 16
private const val GAP = 4

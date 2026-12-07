package io.github.tycho991.kombu.ui.shopping

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * A screen reader's scroll of the row, such as TalkBack's "scroll forward" by a page, as a turn by whole numbers: it
 * goes to [scrollTo] with the position that many [cell] widths from the [centered] one, at least one and at most
 * [last], so that the wheel never rests between two numbers. It replaces the list's own action, which this modifier
 * sets first.
 */
@Composable
internal fun Modifier.wholeNumberScrolls(
    enabled: Boolean,
    last: Int,
    cell: Dp,
    centered: () -> Int,
    scrollTo: (Int) -> Unit,
): Modifier {
    val cellPixels = with(LocalDensity.current) { cell.toPx() }
    return if (!enabled) {
        this
    } else {
        semantics {
            scrollBy { x, _ ->
                val numbers = (x / cellPixels).roundToInt().let { if (it == 0) x.sign.toInt() else it }
                val target = (centered() + numbers).coerceIn(0, last)
                if (target != centered()) scrollTo(target)
                target != centered()
            }
        }
    }
}

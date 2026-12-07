package io.github.tycho991.kombu.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.Area

/** The test tag of the area bar, for the tests that measure it. */
const val AREA_BAR_TAG = "area-bar"

/**
 * The navigation bar between the areas of the app: Material 3's short bar, each area with its symbol and its name below
 * it (spec shopping-list, "Areas of the app"; design D1 of thumb-reach-layout).
 */
@Composable
fun AreaBar(selected: Area, onSelect: (Area) -> Unit, modifier: Modifier = Modifier) {
    ShortNavigationBar(modifier = modifier.testTag(AREA_BAR_TAG)) {
        Area.entries.forEach { area ->
            ShortNavigationBarItem(
                selected = area == selected,
                onClick = { onSelect(area) },
                icon = { Icon(painterResource(area.icon), contentDescription = null) },
                label = { AreaName(stringResource(area.label)) },
            )
        }
    }
}

/**
 * The name of an area on one line: at a large font it shrinks to the width of its item instead of wrapping, down to
 * [MIN_NAME_SIZE] at most, so that the bar keeps its height.
 */
@Composable
private fun AreaName(name: String) {
    val size = LocalTextStyle.current.fontSize
    Text(
        name,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = MIN_NAME_SIZE, maxFontSize = size),
    )
}

/** The smallest size of an area's name, the smallest label size of Material 3. */
private val MIN_NAME_SIZE = 9.sp

private val Area.icon: Int
    get() = when (this) {
        Area.RECIPES -> R.drawable.ic_restaurant
        Area.PLAN -> R.drawable.ic_calendar_month
        Area.SHOPPING -> R.drawable.ic_shopping_cart
        Area.HOUSEHOLD -> R.drawable.ic_cleaning_services
    }

private val Area.label: Int
    get() = when (this) {
        Area.RECIPES -> R.string.area_recipes
        Area.PLAN -> R.string.area_plan
        Area.SHOPPING -> R.string.area_shopping
        Area.HOUSEHOLD -> R.string.area_household
    }

package io.github.tycho991.kombu.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.data.tasks.Area

/** The navigation bar between the areas of the app (spec shopping-list, "Areas of the app"). */
@Composable
fun AreaBar(selected: Area, onSelect: (Area) -> Unit, modifier: Modifier = Modifier) {
    NavigationBar(modifier = modifier) {
        Area.entries.forEach { area ->
            NavigationBarItem(
                selected = area == selected,
                onClick = { onSelect(area) },
                icon = { Icon(painterResource(area.icon), contentDescription = null) },
                label = { Text(stringResource(area.label)) },
            )
        }
    }
}

private val Area.icon: Int
    get() = when (this) {
        Area.RECIPES -> R.drawable.ic_restaurant
        Area.PLAN -> R.drawable.ic_calendar_month
        Area.SHOPPING -> R.drawable.ic_shopping_cart
    }

private val Area.label: Int
    get() = when (this) {
        Area.RECIPES -> R.string.area_recipes
        Area.PLAN -> R.string.area_plan
        Area.SHOPPING -> R.string.area_shopping
    }

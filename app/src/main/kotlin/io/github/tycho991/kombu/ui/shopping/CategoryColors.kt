package io.github.tycho991.kombu.ui.shopping

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup

/**
 * The fixed symbols and colors of the categories (design D3 of shopping-list-layout). They do not follow the dynamic
 * theme, so members comparing the list on different phones see the same color for the same group. Every color is a
 * mid tone on which the white symbol has a contrast of at least 3:1.
 */
internal object CategoryColors {
    /** The symbol and color of each catalog group, in store order. */
    val groups: Map<CatalogGroup, Pair<Int, Color>> = mapOf(
        CatalogGroup.PRODUCE to (R.drawable.ic_eco to Color(0xFF2E7D32)),
        CatalogGroup.BAKERY to (R.drawable.ic_bakery_dining to Color(0xFFA0522D)),
        CatalogGroup.MEAT_FISH to (R.drawable.ic_set_meal to Color(0xFFC62828)),
        CatalogGroup.COLD_SHELF to (R.drawable.ic_kitchen to Color(0xFF0277BD)),
        CatalogGroup.STAPLES to (R.drawable.ic_rice_bowl to Color(0xFF9E7B00)),
        CatalogGroup.CANS_JARS to (R.drawable.ic_inventory_2 to Color(0xFF546E7A)),
        CatalogGroup.SPICES_SAUCES to (R.drawable.ic_soup_kitchen to Color(0xFFE64A19)),
        CatalogGroup.BREAKFAST to (R.drawable.ic_free_breakfast to Color(0xFF6D4C41)),
        CatalogGroup.SWEETS_SNACKS to (R.drawable.ic_cake to Color(0xFFC2185B)),
        CatalogGroup.DRINKS to (R.drawable.ic_local_drink to Color(0xFF283593)),
        CatalogGroup.FROZEN to (R.drawable.ic_ac_unit to Color(0xFF00838F)),
        CatalogGroup.PERSONAL_CARE to (R.drawable.ic_spa to Color(0xFF7B1FA2)),
        CatalogGroup.HOUSEHOLD to (R.drawable.ic_cleaning_services to Color(0xFF00695C)),
    )

    /** The colors of household categories: the group colors, told apart from the groups by the letter. */
    val letterPalette: List<Color> = CatalogGroup.entries.map { groups.getValue(it).second }

    /** The symbol of an item without category. */
    @DrawableRes
    val noneSymbol: Int = R.drawable.ic_label

    /** The background of the neutral symbol. */
    val noneBackground: Color = Color(0xFFE6E0E9)

    /** The neutral symbol's own color. */
    val noneContent: Color = Color(0xFF49454F)

    /** The color of the symbol or letter on every other badge. */
    val content: Color = Color.White
}

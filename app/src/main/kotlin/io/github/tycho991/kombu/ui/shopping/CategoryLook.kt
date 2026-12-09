package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import java.util.Locale

/** How the symbol at the start of an item's row looks (design D2 of shopping-list-layout). */
sealed interface CategoryLook {
    /** A category that names the catalog [group] in any catalog language: the group's symbol and color. */
    data class Group(val group: CatalogGroup) : CategoryLook

    /** Any other category: its first [letter] on the color at [colorIndex] of [CategoryColors.letterPalette]. */
    data class Letter(val letter: String, val colorIndex: Int) : CategoryLook

    /** No category: the neutral symbol. */
    data object None : CategoryLook
}

/**
 * The look of [category] (design D2 of shopping-list-layout): the catalog group it names in [order], or else its
 * first letter, upper-cased with [locale], on a color that follows from the category alone, ignoring case, so that
 * every device shows the same; [CategoryLook.None] without a category or with a blank one. While the catalogs load
 * ([order] is `null`), every category is a letter.
 */
internal fun categoryLook(category: String?, order: GroupOrder?, locale: Locale = Locale.getDefault()): CategoryLook {
    val trimmed = category?.trim().orEmpty()
    val group = trimmed.takeIf { it.isNotEmpty() }?.let { order?.group(it) }
    return when {
        trimmed.isEmpty() -> CategoryLook.None

        group != null -> CategoryLook.Group(group)

        else -> CategoryLook.Letter(
            letter = String(Character.toChars(trimmed.codePointAt(0))).uppercase(locale),
            // String.hashCode is specified by the Java platform, so the index is the same on every device.
            colorIndex = Math.floorMod(trimmed.lowercase(Locale.ROOT).hashCode(), CategoryColors.letterPalette.size),
        )
    }
}

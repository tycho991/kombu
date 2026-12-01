package io.github.tycho991.kombu.shoppingcatalog

/**
 * How recipes treat a catalog item (spec "Pantry staples and items left out of recipes", design D2 of
 * recipe-shopping).
 */
public enum class ItemMark {
    /** A pantry staple, such as salt or oil: listed when a recipe is added to the shopping list, but not selected. */
    PANTRY,

    /** An item a recipe never adds to the shopping list, such as water. */
    LEFT_OUT,
}

/**
 * The marks of the [catalogs] of every language together (design D2 of recipe-shopping): a name has the first mark
 * any of them gives it, so that an English recipe still leaves out `water` in a German household.
 */
public class ItemMarks(private val catalogs: Collection<ShoppingCatalog>) {
    /** The mark of [name] in any of the catalogs, or `null`; see [ShoppingCatalog.markOf]. */
    public fun markOf(name: String): ItemMark? = catalogs.firstNotNullOfOrNull { it.markOf(name) }
}

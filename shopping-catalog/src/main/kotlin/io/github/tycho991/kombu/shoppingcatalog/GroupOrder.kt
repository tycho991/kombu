package io.github.tycho991.kombu.shoppingcatalog

/**
 * The position of a category in the typical walk through a supermarket (design D3 and D7 of shopping-suggestions): a
 * category that equals a group's name in any of the [catalogs], ignoring case, ranks as that group.
 */
public class GroupOrder(catalogs: Collection<ShoppingCatalog>) {
    private val ranks: Map<String, Int> = catalogs
        .flatMap { catalog -> CatalogGroup.entries.map { normalized(catalog.groupName(it)) to it.ordinal } }
        .toMap()

    /** The rank of [category], from 0 for the first group, or `null` when it names no group. */
    public fun rank(category: String): Int? = ranks[normalized(category)]

    /** The order over the catalogs of every language. */
    public companion object {
        /** The group order of the German and English catalogs, loaded once. */
        public val default: GroupOrder by lazy { GroupOrder(CatalogLanguage.entries.map(ShoppingCatalog::load)) }
    }
}

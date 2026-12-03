package io.github.tycho991.kombu.shoppingcatalog

/**
 * The position of a category in the typical walk through a supermarket (design D3 and D7 of shopping-suggestions): a
 * category that equals a group's name in any of the [catalogs], ignoring case, ranks as that group.
 */
public class GroupOrder(catalogs: Collection<ShoppingCatalog>) {
    private val groups: Map<String, CatalogGroup> = catalogs
        .flatMap { catalog -> CatalogGroup.entries.map { normalized(catalog.groupName(it)) to it } }
        .toMap()

    /**
     * The catalog group [category] names in any catalog language, ignoring case, or `null` when it names none (design
     * D1 of shopping-list-layout). The app chooses a category's symbol by it, so symbol and order always agree.
     */
    public fun group(category: String): CatalogGroup? = groups[normalized(category)]

    /** The rank of [category], from 0 for the first group, or `null` when it names no group. */
    public fun rank(category: String): Int? = group(category)?.ordinal

    /** The order over the catalogs of every language. */
    public companion object {
        /** The group order of the German and English catalogs, loaded once. */
        public val default: GroupOrder by lazy { GroupOrder(CatalogLanguage.entries.map(ShoppingCatalog::load)) }
    }
}

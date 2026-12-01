package io.github.tycho991.kombu.shoppingcatalog

import java.util.Locale

/**
 * A group of the starter catalog, such as fruit and vegetables (spec shopping-catalog, "Groups and their order").
 * The declaration order is the order of a typical walk through a supermarket. The names a user sees come from the
 * catalog file of each language, see [ShoppingCatalog.groupName]; the code only knows these language-neutral keys.
 */
public enum class CatalogGroup {
    /** Fruit and vegetables. */
    PRODUCE,

    /** Bread, rolls and pastries. */
    BAKERY,

    /** Meat, sausages and fish. */
    MEAT_FISH,

    /** Dairy products, eggs and other chilled goods. */
    COLD_SHELF,

    /** Pasta, rice, flour, sugar and other staples, and what is needed for baking. */
    STAPLES,

    /** Canned food and food in jars. */
    CANS_JARS,

    /** Spices, oil, vinegar and sauces. */
    SPICES_SAUCES,

    /** Cereals, coffee, tea and spreads. */
    BREAKFAST,

    /** Sweets, chocolate and salty snacks. */
    SWEETS_SNACKS,

    /** Water, juice and other drinks. */
    DRINKS,

    /** Frozen food. */
    FROZEN,

    /** Toiletries and other personal care products. */
    PERSONAL_CARE,

    /** Cleaning products and other household goods. */
    HOUSEHOLD,
}

/** A language the starter catalog exists in (spec shopping-catalog, "Catalog per language"). */
public enum class CatalogLanguage(
    /** The language's locale, for comparing and sorting names. */
    public val locale: Locale,
    /** The name of the language's catalog file, a resource next to this class. */
    internal val fileName: String,
) {
    /** German. */
    GERMAN(Locale.GERMAN, "de.txt"),

    /** English, also used for every language without its own catalog. */
    ENGLISH(Locale.ENGLISH, "en.txt"),
    ;

    /** Choosing the catalog for the app language. */
    public companion object {
        /** The catalog language for the app language [locale]: German for German, English for every other one. */
        public fun of(locale: Locale): CatalogLanguage =
            if (locale.language == Locale.GERMAN.language) GERMAN else ENGLISH
    }
}

/**
 * One item of the starter catalog: its [spellings], such as the singular and the plural, and its [group]. The first
 * spelling is the [name] that Kombu suggests and shows.
 */
public data class CatalogItem(
    /** The item's spellings, the shown one first; never empty. */
    public val spellings: List<String>,
    /** The group the item belongs to. */
    public val group: CatalogGroup,
    /** How recipes treat the item, or `null` for an ordinary item (design D2 of recipe-shopping). */
    public val mark: ItemMark? = null,
) {
    init {
        require(spellings.isNotEmpty()) { "An item needs at least one spelling" }
    }

    /** The name Kombu suggests and shows: the first spelling. */
    public val name: String get() = spellings.first()
}

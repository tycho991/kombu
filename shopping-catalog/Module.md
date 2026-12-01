# Module shopping-catalog

Kombu's own starter catalog for the shopping list, in German and English: which supermarket group an item belongs to, the order in which a typical walk through a supermarket passes the groups, and the suggestions for the input field.

`ShoppingCatalog.load` reads the catalog of a `CatalogLanguage` from a text file per language (one group header per group, one line per item with its spellings), and `CatalogLanguage.of` chooses it for the app language. `groupOf` finds the group of a name: the whole name, the longest end of it, a single word, and in German the end of a compound word (`Vollmilch` → `Milch`). `GroupOrder` ranks a category by the group it names in either language. `Suggestions.rank` orders the suggestions for a typed name: the household's history first, the latest bought first, then catalog items alphabetically.

This module is pure Kotlin/JVM and has no Android dependency.

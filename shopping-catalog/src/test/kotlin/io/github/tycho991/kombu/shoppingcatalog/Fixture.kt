package io.github.tycho991.kombu.shoppingcatalog

/** The text of the test catalog `fixture.txt`. */
internal val FIXTURE: String =
    checkNotNull(object {}.javaClass.getResource("/fixture.txt")).readText(Charsets.UTF_8)

/** The test catalog read as a catalog of [language]. */
internal fun fixture(language: CatalogLanguage = CatalogLanguage.GERMAN): ShoppingCatalog =
    ShoppingCatalog.parse(language, FIXTURE)

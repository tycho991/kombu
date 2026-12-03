package io.github.tycho991.kombu.shoppingcatalog

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Task 1.1 of shopping-list-layout: the catalog group a category names (design D1). */
class GroupOrderTest {
    private val order = GroupOrder.default

    @Test
    fun aGroupNameOfEitherLanguageNamesItsGroup() {
        assertEquals(CatalogGroup.COLD_SHELF, order.group("Kühlregal"))
        assertEquals(CatalogGroup.COLD_SHELF, order.group("Cold shelf"))
        assertEquals(CatalogGroup.PERSONAL_CARE, order.group("Drogerie"))
    }

    @Test
    fun caseAndSurroundingSpacesDoNotMatter() {
        assertEquals(CatalogGroup.FROZEN, order.group("tiefkühl"))
        assertEquals(CatalogGroup.FROZEN, order.group(" FROZEN "))
    }

    @Test
    fun aCategoryOfTheHouseholdNamesNoGroup() {
        assertNull(order.group("Kasse"))
        assertNull(order.group("Bäcker"))
        assertNull(order.rank("Kasse"))
    }

    @Test
    fun theRankIsTheGroupsPositionInTheWalkThroughTheStore() {
        CatalogGroup.entries.forEach { group ->
            CatalogLanguage.entries.map(ShoppingCatalog::load).forEach { catalog ->
                assertEquals(group.ordinal, order.rank(catalog.groupName(group)))
            }
        }
        val walk = listOf("Tiefkühl", "Obst & Gemüse", "Kühlregal").sortedBy { order.rank(it) }
        assertEquals(listOf("Obst & Gemüse", "Kühlregal", "Tiefkühl"), walk)
    }
}

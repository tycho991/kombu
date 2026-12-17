package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.StoreOrder
import io.github.tycho991.kombu.data.tasks.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Collator
import java.util.Locale

/** Task 3.2 of store-order: the groups sorted by a store's learned order (spec "Sorting the list in a store"). */
class ItemGroupingTest {
    private val grouping = ItemGrouping(Collator.getInstance(Locale.GERMAN).apply { strength = Collator.PRIMARY })
    private var ids = 0L

    private fun item(summary: String, category: String? = null) =
        ShoppingItem(++ids, 1, summary, listOfNotNull(category), false, null, TaskState.SYNCED)

    private val open = listOf(
        item("Käse", "Kühlregal"),
        item("Äpfel", "Obst & Gemüse"),
        item("Erbsen", "Tiefkühl"),
        item("Brot", "Bäcker"),
        item("Batterien"),
    )

    private fun names(grouped: Grouped): List<String> =
        grouped.groups.flatMap { group -> group.items.map { it.summary } }

    @Test
    fun theSpecsExample() {
        val learned = StoreOrder(mapOf("Tiefkühl" to 0.0, "Obst & Gemüse" to 1.5, "Kühlregal" to 3.0))

        val grouped = grouping.grouped(open, null, learned)

        assertEquals(listOf("Erbsen", "Äpfel", "Käse", "Brot", "Batterien"), names(grouped))
        assertTrue(grouped.learned)
    }

    @Test
    fun oneLearnedCategoryIsTooLittle() {
        val grouped = grouping.grouped(open, null, StoreOrder(mapOf("Tiefkühl" to 0.0, "Haushalt" to 1.0)))

        assertEquals(listOf("Brot", "Käse", "Äpfel", "Erbsen", "Batterien"), names(grouped))
        assertFalse(grouped.learned)
        assertEquals(grouping.groups(open, null), grouped.groups)
    }

    @Test
    fun withoutAnOrderTheUsualOrderHolds() {
        val grouped = grouping.grouped(open, null, null)

        assertEquals(listOf("Brot", "Käse", "Äpfel", "Erbsen", "Batterien"), names(grouped))
        assertFalse(grouped.learned)
    }

    @Test
    fun tiesKeepTheUsualOrder() {
        val learned = StoreOrder(mapOf("Tiefkühl" to 1.0, "Kühlregal" to 1.0, "Bäcker" to 1.0))

        val grouped = grouping.grouped(open, null, learned)

        assertEquals(listOf("Brot", "Käse", "Erbsen", "Äpfel", "Batterien"), names(grouped))
    }

    @Test
    fun categoriesThatDifferOnlyInCaseMeet() {
        val learned = StoreOrder(mapOf("tiefkühl" to 0.0, "KÜHLREGAL" to 2.0, "kühlregal" to 1.0))

        val grouped = grouping.grouped(open, null, learned)

        assertEquals(listOf("Erbsen", "Käse", "Brot", "Äpfel", "Batterien"), names(grouped))
    }
}

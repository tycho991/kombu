package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.LocalTaskList
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ingredientparser.ShoppingIngredient
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.text.Collator
import java.util.Locale

/** Task 3.2 of recipe-shopping: putting a recipe's ingredients on a list (design D3). */
@RunWith(RobolectricTestRunner::class)
class ItemAdderTest : ShoppingTestBase() {
    private lateinit var list: LocalTaskList
    private lateinit var adder: ItemAdder

    @Before
    fun setUp() {
        app = apps.create()
        list = chosen("einkauf", "Einkauf")
        val collator = Collator.getInstance(Locale.GERMAN).apply { strength = Collator.PRIMARY }
        adder = ItemAdder(app.tasks, ShoppingCatalogs(), CatalogLanguage.GERMAN, collator)
    }

    private fun add(vararg entries: Pair<String, String?>): Int = runBlocking {
        adder.addAll(list.localId, entries.map { (name, quantity) -> ShoppingIngredient(name, quantity?.let(::q)) })
    }

    private fun named(name: String) = items(list).filter { it.summary == name }

    @Test
    fun `an open item gets the sum when both quantities add up`() {
        item(list, "Mehl", quantity = "500 g")

        add("mehl" to "250 g")

        val mehl = named("Mehl").single()
        assertEquals("750 g", mehl.quantity)
        assertEquals(TaskState.CHANGED, mehl.state)
    }

    @Test
    fun `an open item stays unchanged without a quantity or with one that does not add up`() {
        item(list, "Olivenöl")
        item(list, "Butter", quantity = "1 package")
        item(list, "Milch", quantity = "1 l")

        add("Olivenöl" to null, "Butter" to "250 g", "Milch" to null)

        listOf("Olivenöl" to null, "Butter" to "1 package", "Milch" to "1 l").forEach { (name, quantity) ->
            val item = named(name).single()
            assertEquals(name, quantity, item.quantity)
            assertEquals(name, TaskState.SYNCED, item.state)
        }
    }

    @Test
    fun `a done item is reopened with the row's quantity, the latest of two`() {
        bought(list, "Zwiebeln", app.now - WEEK, category = "Obst & Gemüse", quantity = "5", uid = "old")
        bought(list, "Zwiebeln", app.now - DAY, category = "Obst & Gemüse", uid = "new")

        add("Zwiebeln" to "3")

        val zwiebeln = named("Zwiebeln")
        assertEquals(2, zwiebeln.size)
        val reopened = zwiebeln.single { !it.completed }
        assertEquals("3", reopened.quantity)
        assertEquals("Obst & Gemüse", reopened.category)
        assertEquals(zwiebeln.maxOf { it.localId }, reopened.localId)
    }

    @Test
    fun `a done item without quantity in the row is reopened without one`() {
        bought(list, "Salz", app.now - DAY, quantity = "1")

        add("Salz" to null)

        val salz = named("Salz").single()
        assertFalse(salz.completed)
        assertNull(salz.quantity)
        assertEquals("Gewürze, Öl & Saucen", salz.category)
    }

    @Test
    fun `a new item gets its category from the household or the catalog`() {
        val drogerie = chosen("drogerie", "Drogerie")
        item(drogerie, "Kichererbsen", category = "Hülsenfrüchte")

        add("Kichererbsen" to "1 can", "Äpfel" to "3", "Geburtstagskarte" to null)

        assertEquals("Hülsenfrüchte", named("Kichererbsen").single { it.listId == list.localId }.category)
        assertEquals("1 can", named("Kichererbsen").single { it.listId == list.localId }.quantity)
        assertEquals("Obst & Gemüse", named("Äpfel").single().category)
        assertNull(named("Geburtstagskarte").single().category)
    }

    @Test
    fun `no second open item and the count of entries`() {
        item(list, "Mehl", quantity = "500 g")
        bought(list, "Eier", app.now - DAY)

        val count = add("Mehl" to "200 g", "Eier" to "6", "Zucker" to "100 g")

        assertEquals(3, count)
        assertEquals(1, named("Mehl").size)
        assertEquals(1, named("Eier").size)
        assertEquals(3, items(list).count { !it.completed })
    }

    @Test
    fun `entries the store refuses are not counted`() {
        runBlocking { app.taskStore.replaceList(list, list.copy(writable = false)) }

        val count = add("Mehl" to "200 g", "Zucker" to "100 g")

        assertEquals(0, count)
        assertEquals(0, items(list).size)
    }

    private fun q(stored: String) = checkNotNull(ShoppingQuantity.parse(stored)) { stored }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1_000L
        const val WEEK = 7 * DAY
    }
}

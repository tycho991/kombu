package io.github.tycho991.kombu.data.recipes

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Task 2.3 of thumb-reach-layout: the cooking history on the device (spec "Cooking history" of recipe-browsing). */
@RunWith(RobolectricTestRunner::class)
class CookingHistoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val database = inMemoryDatabase()
    private val repository by lazy { RecipeRepository(database, ImageStore(File(folder.root, "images"))) { NOW } }

    @After
    fun close() {
        database.close()
    }

    private suspend fun starts(): Map<Long, List<Long>> = repository.cookingStarts().first()

    @Test
    fun cookingCounts() = runTest {
        val soup = repository.create(recipe("Linsensuppe"))

        repository.recordCooking(soup, NOW)

        assertEquals(mapOf(soup to listOf(NOW)), starts())
    }

    @Test
    fun forgetsStartsOlderThanAYear() = runTest {
        val soup = repository.create(recipe("Linsensuppe"))
        val cake = repository.create(recipe("Linzer Torte"))
        repository.recordCooking(soup, NOW - 400 * DAY)
        repository.recordCooking(cake, NOW - 400 * DAY)
        repository.recordCooking(soup, NOW - 300 * DAY)

        repository.recordCooking(soup, NOW)

        assertEquals(mapOf(soup to listOf(NOW - 300 * DAY, NOW), cake to listOf(NOW - 400 * DAY)), starts())
    }

    @Test
    fun deletingTheRecipeRemovesItsStarts() = runTest {
        val soup = repository.create(recipe("Linsensuppe"))
        val cake = repository.create(recipe("Linzer Torte"))
        repository.recordCooking(soup, NOW)
        repository.recordCooking(cake, NOW)

        repository.delete(soup)
        repository.recordCooking(soup, NOW)

        assertEquals(mapOf(cake to listOf(NOW)), starts())
    }

    @Test
    fun logoutLeavesNone() = runTest {
        repository.recordCooking(repository.create(recipe("Linsensuppe")), NOW)

        repository.clearAll()

        assertEquals(emptyMap<Long, List<Long>>(), starts())
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val NOW = 1_800_000_000_000L
    }
}

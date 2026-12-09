package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.db.toEntity
import io.github.tycho991.kombu.data.recipes.inMemoryDatabase
import io.github.tycho991.kombu.data.recipes.synced
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Task 3.2 of meal-plan: a meal waiting for its recipe learns the recipe's Cookbook id (design D6). */
@RunWith(RobolectricTestRunner::class)
class RoomRecipeIdsTest {
    private val database = inMemoryDatabase()
    private val ids = RoomRecipeIds(database)

    @After
    fun close() {
        database.close()
    }

    @Test
    fun anUploadedRecipeHasItsCookbookId() = runTest {
        val localId = database.recipeDao().insert(synced("Linsensuppe", "12").toEntity())

        assertEquals(RecipeId.Known("12"), ids.of(localId))
    }

    @Test
    fun aRecipeNotUploadedYetWaits() = runTest {
        val recipe = synced("Dal", "x").copy(remoteId = null, state = RecipeState.CREATED)
        val localId = database.recipeDao().insert(recipe.toEntity())

        assertEquals(RecipeId.Waiting, ids.of(localId))
    }

    @Test
    fun aRecipeRemovedBeforeItsUploadIsGone() = runTest {
        val removed = synced("Curry", "x").copy(remoteId = null, state = RecipeState.DELETED)
        val localId = database.recipeDao().insert(removed.toEntity())

        assertEquals(RecipeId.Gone, ids.of(localId))
        assertEquals(RecipeId.Gone, ids.of(999))
    }
}

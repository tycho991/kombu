package io.github.tycho991.kombu.data.meals

import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.data.recipes.SyncProblem
import io.github.tycho991.kombu.data.recipes.db.KombuDatabase

/**
 * The local plan as the meal sync engine needs it (design D6 of meal-plan); [RoomMealStore] implements it, and tests
 * use an in-memory one. Writes are compare-and-set: they apply only if the stored row still equals what the engine
 * read, so an edit the user made meanwhile is never overwritten.
 */
interface LocalMealStore {
    /** The plan calendar, or `null` when none is chosen. */
    suspend fun calendar(): PlanCalendar?

    /** Replaces [expected] by [updated] if the stored calendar still equals [expected]. */
    suspend fun replaceCalendar(expected: PlanCalendar, updated: PlanCalendar): Boolean

    /** Every meal of the calendar [calendarId], deleted and unreadable ones included. */
    suspend fun meals(calendarId: Long): List<LocalMeal>

    /** Meals waiting for upload, oldest change first. */
    suspend fun pending(): List<LocalMeal>

    /** Stores a new meal, or returns `null` if its calendar no longer exists or a meal has its address. */
    suspend fun insert(meal: LocalMeal): LocalMeal?

    /** Replaces [expected] by [updated] if the stored meal still equals [expected]. */
    suspend fun replace(expected: LocalMeal, updated: LocalMeal): Boolean

    /** Removes [expected] if the stored meal still equals it. */
    suspend fun remove(expected: LocalMeal): Boolean

    /** The counter of local changes, to notice changes made during a run. */
    suspend fun localChangeSeq(): Long

    /** Records a successful meal sync at [at] (epoch milliseconds) and clears the problem. */
    suspend fun recordSuccess(at: Long)

    /** Records why the last meal sync failed. */
    suspend fun recordProblem(problem: SyncProblem)
}

/** The Cookbook ids of local recipes, for meals planned before their recipe was uploaded (design D6 of meal-plan). */
fun interface RecipeIds {
    /** What is known about the Cookbook id of the local recipe [localId]. */
    suspend fun of(localId: Long): RecipeId
}

/** The Cookbook id of a local recipe, as far as the device knows it. */
sealed interface RecipeId {
    /** The recipe was uploaded and has [remoteId]. */
    data class Known(val remoteId: String) : RecipeId

    /** The recipe is on the device but not uploaded yet. */
    data object Waiting : RecipeId

    /** The recipe was removed before it was ever uploaded, so the meal keeps its title only. */
    data object Gone : RecipeId
}

/** [RecipeIds] read from the local recipes. */
class RoomRecipeIds(private val database: KombuDatabase) : RecipeIds {
    override suspend fun of(localId: Long): RecipeId {
        val recipe = database.recipeDao().byLocalId(localId)
        val remoteId = recipe?.remoteId
        return when {
            remoteId != null -> RecipeId.Known(remoteId)
            recipe != null && recipe.state != RecipeState.DELETED -> RecipeId.Waiting
            else -> RecipeId.Gone
        }
    }
}

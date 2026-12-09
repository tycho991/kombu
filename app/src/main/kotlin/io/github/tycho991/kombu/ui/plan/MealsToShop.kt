package io.github.tycho991.kombu.ui.plan

import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.data.meals.MealRepository
import io.github.tycho991.kombu.data.recipes.RecipeRepository
import io.github.tycho991.kombu.ui.recipes.scalingFactor
import io.github.tycho991.kombu.ui.recipes.shopping.ShoppingPart
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * The planned meals of some days for the shopping sheet: one part per meal with a recipe on the device, and the
 * meals left out [withoutRecipe] or because their recipe is missing ([recipeMissing]).
 */
data class MealsToShop(val parts: List<ShoppingPart>, val withoutRecipe: List<String>, val recipeMissing: List<String>)

/**
 * The meals from [first] up to and including [last] (design D9 of meal-plan). Each recipe's ingredients are scaled
 * to its meal's servings, or left unscaled when the recipe or the meal states none.
 */
internal suspend fun mealsToShop(
    meals: MealRepository,
    recipes: RecipeRepository,
    first: LocalDate,
    last: LocalDate,
): MealsToShop {
    val parts = mutableListOf<ShoppingPart>()
    val withoutRecipe = mutableListOf<String>()
    val recipeMissing = mutableListOf<String>()
    meals.mealsFrom(first, last).sortedBy { it.start }.forEach { meal ->
        val values = meals.recipeOf(meal)?.let { recipes.recipe(it).first()?.shown }?.let(RecipeFields::read)
        when {
            meal.recipeId == null && meal.pendingRecipeLocalId == null -> withoutRecipe += meal.title
            values == null -> recipeMissing += meal.title
            else -> parts += ShoppingPart(values.ingredients, scalingFactor(values.servings, meal.servings), meal.title)
        }
    }
    return MealsToShop(parts, withoutRecipe, recipeMissing)
}

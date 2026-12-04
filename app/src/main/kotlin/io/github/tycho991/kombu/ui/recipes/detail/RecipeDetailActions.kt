package io.github.tycho991.kombu.ui.recipes.detail

/** The callbacks of [RecipeDetailScreen]; edit, resolve and cook lead to other screens. */
data class RecipeDetailActions(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onResolve: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onServings: (Int) -> Unit = {},
    val onOpenSource: (String) -> Unit = {},
    /** Starts cooking mode with the servings the view shows, `null` when the recipe states none. */
    val onCook: (Int?) -> Unit = {},
    /** Opens the sheet that puts the ingredients on a shopping list; `null` when the view does not offer it. */
    val onShop: (() -> Unit)? = null,
    /** Plans the recipe with the servings the view shows; `null` when the view does not offer it. */
    val onPlan: (() -> Unit)? = null,
)

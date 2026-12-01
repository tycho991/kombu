package io.github.tycho991.kombu.ui.recipes.shopping

/** The callbacks of [RecipeShoppingSheet]. */
data class RecipeShoppingActions(
    val onChoose: (Long) -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

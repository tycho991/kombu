package io.github.tycho991.kombu.ui.recipes.detail

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tycho991.kombu.R
import io.github.tycho991.kombu.ui.BusyWhile
import io.github.tycho991.kombu.ui.recipes.plan.PlanRecipeHost
import io.github.tycho991.kombu.ui.recipes.plan.PlanRecipeViewModel
import io.github.tycho991.kombu.ui.recipes.plan.RecipeToPlan
import io.github.tycho991.kombu.ui.recipes.scalingFactor
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingHost
import io.github.tycho991.kombu.ui.recipes.shopping.RecipeShoppingViewModel
import java.time.LocalDate

/**
 * The recipe view with its [viewModel] (spec recipe-browsing, "Recipe view"). [onClose] is called when the recipe
 * disappears, for example after it was deleted. With [shopping], the view offers to put the ingredients on a shopping
 * list (spec recipe-shopping), and [onOpenList] opens the shopping list after adding.
 */
@Composable
fun RecipeDetailRoute(
    viewModel: RecipeDetailViewModel,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onEdit: () -> Unit = {},
    onResolve: () -> Unit = {},
    onCook: (Int?) -> Unit = {},
    shopping: RecipeShoppingViewModel? = null,
    onOpenList: () -> Unit = {},
    planning: RecipePlanning? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbars = remember { SnackbarHostState() }
    val shown = state as? RecipeDetailUiState.Shown
    LaunchedEffect(state is RecipeDetailUiState.Gone) {
        if (state is RecipeDetailUiState.Gone) onClose()
    }
    RecipeDetailScreen(
        state = state,
        actions = RecipeDetailActions(
            onBack = onBack,
            onEdit = onEdit,
            onResolve = onResolve,
            onDelete = viewModel::delete,
            onServings = viewModel::setServings,
            onOpenSource = { openSource(context, it) },
            onCook = onCook,
            onShop = shopping?.let { sheet ->
                {
                    shown?.let {
                        val values = it.recipe.values
                        sheet.open(values.ingredients, scalingFactor(values.servings, it.servings), it.servings)
                    }
                }
            },
            onPlan = planning?.let { plan ->
                {
                    shown?.let {
                        val name = it.recipe.values.name.orEmpty()
                        plan.viewModel.start(RecipeToPlan(it.recipe.localId, name, it.servings))
                    }
                }
            },
        ),
        snackbars = snackbars,
    )
    if (shopping != null) RecipeShoppingHost(shopping, snackbars, onOpenList)
    if (planning != null) PlanRecipeHost(planning.viewModel, snackbars, planning.onShowPlan, planning.onChooseCalendar)
}

/** Planning the recipe from its view, with the ways to the plan afterwards and to the plan calendar choice. */
class RecipePlanning(
    val viewModel: PlanRecipeViewModel,
    val onShowPlan: (LocalDate) -> Unit,
    val onChooseCalendar: () -> Unit,
)

/** The recipe view: the recipe, its sync state, scaled servings, edit and delete, and the way into cooking mode. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    state: RecipeDetailUiState,
    modifier: Modifier = Modifier,
    actions: RecipeDetailActions = RecipeDetailActions(),
    snackbars: SnackbarHostState = remember { SnackbarHostState() },
) {
    val shown = state as? RecipeDetailUiState.Shown
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.account_back))
                    }
                },
                actions = {
                    if (shown != null) TopBarActions(shown, actions, onDelete = { confirmingDelete = true })
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
        floatingActionButton = {
            if (shown != null) {
                val label = stringResource(R.string.detail_cook)
                ExtendedFloatingActionButton(
                    onClick = { actions.onCook(shown.servings) },
                    // Material 3 keeps the text out of the merged semantics; screen readers need the label here.
                    modifier = Modifier.semantics { contentDescription = label },
                    icon = { Icon(painterResource(R.drawable.ic_restaurant), contentDescription = null) },
                    text = { Text(label) },
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
            if (shown == null) CircularProgressIndicator() else RecipeContent(shown, actions)
        }
    }
    if (confirmingDelete && shown != null) {
        DeleteDialog(
            name = shown.recipe.values.name.orEmpty(),
            onConfirm = {
                confirmingDelete = false
                actions.onDelete()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}

/** Plan, shopping, edit and delete in the top bar; in a conflict, edit and delete lead to resolving it first. */
@Composable
private fun TopBarActions(shown: RecipeDetailUiState.Shown, actions: RecipeDetailActions, onDelete: () -> Unit) {
    actions.onPlan?.let { onPlan ->
        IconButton(onClick = onPlan) {
            Icon(painterResource(R.drawable.ic_calendar_month), stringResource(R.string.recipe_plan_action))
        }
    }
    val onShop = actions.onShop
    if (onShop != null && shown.recipe.values.ingredients.isNotEmpty()) {
        IconButton(onClick = onShop) {
            Icon(painterResource(R.drawable.ic_shopping_cart), stringResource(R.string.recipe_shopping_action))
        }
    }
    val inConflict = shown.recipe.inConflict
    IconButton(onClick = if (inConflict) actions.onResolve else actions.onEdit) {
        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.detail_edit))
    }
    IconButton(onClick = if (inConflict) actions.onResolve else onDelete) {
        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.detail_delete))
    }
}

@Composable
private fun DeleteDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    BusyWhile()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_confirm_title)) },
        text = { Text(stringResource(R.string.delete_confirm_text, name)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_dismiss)) } },
    )
}

/** Opens the recipe's source link in a Custom Tab; without a browser nothing happens (design D10). */
private fun openSource(context: Context, url: String) {
    try {
        CustomTabsIntent.Builder().build().launchUrl(context, url.toUri())
    } catch (ignored: ActivityNotFoundException) {
        // No browser installed or enabled; the link is the only network action and Kombu's state is untouched.
    }
}

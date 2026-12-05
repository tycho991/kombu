# Design

## Context

thumb-reach-layout (still open, device check pending) built the two bottom fields:
- **Shopping:** `AddItemBar` in `ui/shopping/AddItemBar.kt`. It is a `Column` with `imePadding()` that holds the `SuggestionList` and a private `AddItemField`: a filled `TextField` with `CircleShape`, transparent indicators, `ic_add` at the start, an `ic_arrow_upward` button at the end while there is text, and padding 16/8 dp. It calls `ClearFocusWhenKeyboardCloses()`.
- **Recipes:** `SearchBar` in `ui/recipes/list/RecipeListScreen.kt`. It is built the same way, but its field is an `OutlinedTextField` with `ic_search` and an `ic_close` clear button. The recipe list has no snackbar host.
- **Ranking:** the recipe suggestions are ranked in `RecipeListViewModel`. It combines `plannedTimes` (`MealRepository.recipeTimes()`) with `recipes.cookingStarts()`, turns them into weights with `likelihood`, and calls `recipeSuggestions(query, names, weights, locale)`.

The plan has no bottom bar. `PlanScreen` is a `Scaffold` with a top bar, a snackbar host and a content `Column`: notices, `WeekBar`, and the week. `PlanViewModel` already holds the recipe choices with their servings (`RecipeChoice`), offers `showWeekOf(date)`, and knows whether the plan is `editable`.

Planning from the recipe view is `PlanRecipeViewModel` and `PlanRecipeHost` in `ui/recipes/plan/`. `start(RecipeToPlan)` checks the calendar and opens the day and slot dialog, or refuses. `plan(date, slot)` adds the meal and syncs. The host shows the dialog and the two messages ("Show" and "Choose").

## Goals / Non-Goals

**Goals:**
- one composable owns the look of the bottom field, so the three areas cannot drift apart;
- the symbols of coming functions are data passed to that composable, so a later change replaces a "coming soon" action with the real one without touching the look;
- the plan's bar reuses the existing planning flow and ranking, with no second implementation.

**Non-Goals:**
- changing `SuggestionList`, the ranking or any history;
- a generic "coming soon" framework beyond the notice: each function's later change decides its own permission, UI and flow.

## Decisions

### D1: One `BottomInputBar` composable in `ui/`

`ui/BottomInputBar.kt` holds the shared bar:

```kotlin
@Composable
fun <T> BottomInputBar(
    text: String,
    onText: (String) -> Unit,
    hint: String,
    leading: Painter,
    suggestions: List<T>,         // shown above the field while it is focused
    suggestionLabel: String,      // content description of the list
    suggestionKey: (T) -> Any,
    suggestionName: (T) -> String,
    suggestionLeading: @Composable (T) -> Unit,
    onChoose: (T) -> Unit,
    textAction: InputAction?,     // shown at the end while there is text (add, clear)
    coming: List<ComingFunction>, // shown at the end while the field is empty
    onComing: (ComingFunction) -> Unit,
    onSubmit: () -> Unit = {},
    modifier: Modifier = Modifier,
)
```

The field moves out of `AddItemField` unchanged: `TextField`, `CircleShape`, transparent indicators, single line, padding 16/8 dp. The bar also owns the focus state, the `imePadding()`, `ClearFocusWhenKeyboardCloses()`, and the rule that suggestions show only while focused. Each area's bar becomes a thin wrapper:
- `AddItemBar` keeps the category badge and the duplicate handling;
- `SearchBar` keeps clearing focus before it opens a recipe;
- the new `PlanBar` plans a recipe.

Alternative: a shared `Modifier` and colors object that each area applies to its own field. Rejected, because the place of the actions, the focus handling and the suggestion list would still be copied three times. That copying is how the two fields drifted apart in the first place.

### D2: Coming functions as an enum with their strings and symbols

```kotlin
enum class ComingFunction(@StringRes val label: Int, @DrawableRes val icon: Int) {
    VOICE(R.string.input_voice, R.drawable.ic_mic),
    RECIPE_LINK(R.string.input_recipe_link, R.drawable.ic_link),
    RECIPE_PHOTO(R.string.input_recipe_photo, R.drawable.ic_photo_camera),
}
```

Each symbol is an `IconButton` whose content description is the function's name. Shopping and plan pass `listOf(VOICE)`. Recipes pass `listOf(RECIPE_LINK, RECIPE_PHOTO, VOICE)`, so the microphone sits at the same place, the end of the field, in every area.

`onComing` shows a snackbar with `input_coming_soon` ("%1$s: coming soon" / "%1$s: kommt bald") in the area's snackbar host, with `SnackbarDuration.Short`. A tap on a symbol does not move the focus or change the text. When a function arrives, its change removes the enum value from the "coming" list and passes a real action.

Alternatives:
- disabled symbols: rejected by the maintainer ("tappable with notice"), and disabled controls are hard to discover with a screen reader;
- a tooltip instead of a snackbar: tooltips need a long press and are easy to miss.

### D3: Symbols only while the field is empty

While there is text, the end of the field holds only the `textAction`: the add arrow (shopping) or the clear button (recipes, plan). While it is empty, it holds the coming functions. In the recipe list, three 48 dp buttons and the leading symbol leave about 180 dp for the hint on a 411 dp wide screen, which fits "Search recipes" / "Rezepte suchen". Typing would leave too little room if the symbols stayed.

Alternative: put the symbols outside the field, next to it. Rejected, because the field then gets narrower in the recipe list than in the other areas, which breaks the shared look.

### D4: The plan's bar reuses `PlanRecipeViewModel`, hosted on the plan screen

`PlanEntry` creates a `PlanRecipeViewModel` like the recipe view's entry does and passes it to `PlanRoute`. `PlanScreen` gets a `bottomBar` when `state.editable`, showing `PlanBar`:
- leading symbol `ic_calendar_month`;
- hint `plan_add_recipe_hint` ("Plan a recipe" / "Rezept einplanen");
- clear as the text action;
- the microphone as a coming function.

Choosing a suggestion empties the field, clears the focus, and calls `start(RecipeToPlan(localId, name, servings))` with the recipe's own servings from `RecipeChoice`. `PlanRecipeHost` is reused unchanged:
- **"Show"** calls `PlanViewModel.showWeekOf(date)` instead of navigating;
- **"Choose"** opens the plan calendars, as in the recipe view.

On a read-only or gone calendar there is no bar (`editable` is false). The host's refusal message therefore only appears if the calendar changes between the tap and the planning, the same race the recipe view already handles.

Alternatives:
- open the existing `MealSheet` with the recipe preselected: rejected, because the sheet starts from a known slot, while the bar must ask for the day and slot;
- a second dialog: rejected, because it duplicates D9 of meal-plan.

### D5: Shared recipe ranking

The combination of planned times and cooking starts moves from `RecipeListViewModel` into a function in `ui/Likelihood.kt`:

```kotlin
fun recipeWeights(planned: Map<Long, List<Long>>, cooked: Map<Long, List<Long>>, now: Long): Map<Long, Double>
```

Both view models call it. `PlanViewModel` gets `plannedTimes` from `MealRepository.recipeTimes()` and `recipes.cookingStarts()`. It also keeps the bar's query in its own state, like the recipe list's search text does, and exposes `suggestions: List<RecipeSuggestion>` built from `recipeSuggestions(query, choices, weights, locale)`. The query is Compose state in the view model, so typing stays immediate, as in the recipe list.

### D6: Strings

New strings, each in `values/` and `values-de/`:

| Key | English | German |
|---|---|---|
| `input_voice` | Voice input | Spracheingabe |
| `input_recipe_link` | Recipe from a link | Rezept aus Link |
| `input_recipe_photo` | Recipe from a photo | Rezept aus Foto |
| `input_coming_soon` | %1$s: coming soon | %1$s: kommt bald |
| `plan_add_recipe_hint` | Plan a recipe | Rezept einplanen |
| `plan_clear` | Clear | Leeren |

The plan's suggestions reuse `recipes_suggestions`.

## Risks / Trade-offs

- [The recipe search loses the outline that set it apart as a search] → The search symbol and the hint "Search recipes" still say what it is. The maintainer asked for the shopping field's look.
- [Three symbols crowd small screens] → They show only while the field is empty (D3). A Robolectric test at 360 dp checks that the hint is not cut.
- [Symbols for functions that do not exist yet can disappoint] → The notice says "coming soon" plainly, as the maintainer decided. Each later change replaces one symbol's action.
- [The plan's bar takes height from the week] → It is the same 64 dp the other areas spend. The week scrolls, and the day cards' "+" stays for slot-first planning.
- [thumb-reach-layout is not archived yet] → This change adds no delta to its requirements; it only adds `input-bar` and one meal-plan requirement. It is archived after thumb-reach-layout.

## Migration Plan

No data or sync change, so there is nothing to migrate. Rollback is reverting the commits.

## Test strategy

- **JVM (plain):** `recipeWeights` in `LikelihoodTest`.
- **Robolectric with `@GraphicsMode(NATIVE)`:**
  - **`BottomInputBarTest`:**
    - shape and padding;
    - the symbols while empty and the text action while typing;
    - the content descriptions;
    - a tap on a coming function calls `onComing` and leaves the text unchanged.
  - **One test per area for the shared look:**
    - the bounds and height of the three fields are equal;
    - each sits directly above the area bar;
    - each shows its symbols;
    - a tap shows "Voice input: coming soon".
  - **`PlanBarTest`, extending `PlanTestBase`:**
    - the bar is shown on a writable plan, and not on a read-only one;
    - likely and matching suggestions;
    - choosing a suggestion opens the day dialog; planning puts the meal into the chosen slot with the recipe's servings; "Show" switches to the planned week.
  - Existing `RecipeSearchTest` and `RecipeListTest` checks that rely on the outlined field are adapted, not dropped.
- **Coverage:** the new code is UI and view model code, covered by these tests. The thresholds stay as they are.
- **Device check (Pixel, with the maintainer's OK):** the look in all three areas, the symbols and notice with TalkBack, and planning from the plan's bar with the keyboard open.

This change does not talk to the server beyond the existing meal write of `PlanRecipeViewModel`. It works offline, and a failed write ends in the existing refusal message.

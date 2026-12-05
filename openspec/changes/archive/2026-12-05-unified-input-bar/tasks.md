# Tasks

## 1. Shared bottom bar

- [x] 1.1 Add `ComingFunction` and the drawables `ic_mic`, `ic_link` and `ic_photo_camera` from Material Symbols, with the same license note as the existing symbols. Add the strings `input_voice`, `input_recipe_link`, `input_recipe_photo` and `input_coming_soon` in `values/` and `values-de/` (design D2, D6).
- [x] 1.2 Add `BottomInputBar` in `ui/BottomInputBar.kt` (design D1, D3). Move the field's look out of `AddItemField`: filled `TextField`, `CircleShape`, transparent indicators, padding 16/8 dp. The bar also owns the focus, `imePadding()`, `ClearFocusWhenKeyboardCloses()` and the `SuggestionList` above the field. Verify with a Robolectric test `BottomInputBarTest`:
  - while the field is empty, the coming functions are shown at its end, and their content descriptions are the function names (spec "Symbols of coming functions", scenario "Names for screen readers");
  - while the field holds text, only the text action is shown ("Typing makes room");
  - a tap on a coming function calls `onComing` and leaves the text unchanged ("Notice for a function that is not built yet");
  - the suggestions show only while the field is focused.

## 2. Shopping and recipes on the shared bar

- [x] 2.1 Make `AddItemBar` a wrapper of `BottomInputBar`: `ic_add`, the hint, the add arrow as the text action, and `VOICE` as the only coming function. The microphone's notice goes to the list's snackbar host. `ShoppingSuggestionsTest`, `ShoppingSuggestionsGermanTest` and `ShoppingListTest.fieldAtTheBottom` stay green.
- [x] 2.2 Make `SearchBar` in `RecipeListScreen` a wrapper of `BottomInputBar`: `ic_search`, "Search recipes", the clear button as the text action, and `RECIPE_LINK`, `RECIPE_PHOTO` and `VOICE` as coming functions. Give the recipe list a snackbar host for the notice. Adapt the checks in `RecipeSearchTest` and `RecipeListTest` that rely on the outlined field, without dropping any. Verify with a Robolectric test:
  - the empty field shows the link symbol, the camera and the microphone ("Symbols in the recipe list");
  - typing `lin` shows the clear button ("The recipe search keeps its clear button");
  - tapping the camera shows "Recipe from a photo: coming soon" ("Tapping the camera");
  - at a width of 360 dp, the hint is not cut.

## 3. Plan bar

- [x] 3.1 Move the combination of planned times and cooking starts into `recipeWeights(planned, cooked, now)` in `ui/Likelihood.kt`, and use it in `RecipeListViewModel` (design D5). Cover it in `LikelihoodTest`. `RecipeSearchTest` stays green.
- [x] 3.2 Give `PlanViewModel` the bar's query as Compose state, and `suggestions` built from `recipeTimes()`, `cookingStarts()`, `recipeWeights` and `recipeSuggestions` over its recipe choices (design D5). Wire `plannedTimes` in `PlanEntry`. Add the strings `plan_add_recipe_hint` and `plan_clear` in `values/` and `values-de/` (design D6).
- [x] 3.3 Add `PlanBar` and show it as the plan screen's `bottomBar` while the plan is `editable` (design D4). Create a `PlanRecipeViewModel` in `PlanEntry` and host `PlanRecipeHost` on the plan screen, with "Show" calling `showWeekOf` and "Choose" opening the plan calendars. Choosing a suggestion empties the field, clears the focus and starts the dialog with the recipe's servings. Verify with a Robolectric test `PlanBarTest` on `PlanTestBase`, one per scenario of spec meal-plan "Recipe field at the bottom of the plan" and "Planning a suggestion":
  - the field sits below the week and above the area bar ("Field at the bottom of the plan");
  - likely recipes from a planned meal and a cooking start ("Likely recipes");
  - `lin` matches by word ("Matching recipes");
  - choosing `Pfannkuchen` with 4 servings and Sunday's breakfast plans it there, and empties the field ("Planning a suggestion");
  - "Show" after planning a day of next week shows next week ("Showing the planned week");
  - a read-only plan shows no field ("Read-only plan");
  - tapping the microphone shows "Voice input: coming soon", and the field stays as it was ("Tapping the microphone").

## 4. Same look everywhere and checks

- [x] 4.1 Add a Robolectric test that opens the recipe list, the plan and a shopping list. It checks that the three fields have the same height and the same space to the screen edges, that each sits directly above the area bar, and that each shows its own symbol and hint (spec "Same input bar in every area", scenarios "Same look in all areas" and "Own symbol and hint per area").
- [x] 4.2 Run `./gradlew build`: tests, coverage thresholds, detekt, ktlint, Android Lint and warnings as errors, all green, with no new baseline and no suppression without a justifying comment.
- [ ] 4.3 Device check on the Pixel, only with the maintainer's OK; restore the screen timeout afterwards:
  - the look in all three areas;
  - the symbols and the notice, also with TalkBack;
  - planning from the plan's bar with the keyboard open, and "Show".
  - Skipped: archived without this device check on the maintainer's decision (2026-12-05); open findings from a later check on the phone become a new change.
  - Checked afterwards on 2026-12-05 on the Pixel 8 with the release `v0.2.0-dev.9`, with the maintainer's OK:
    - the same bar in all three areas, with the right symbols and hints; the plan's suggestion, matching while typing, the day and slot dialog, and cancelling it keeps the text (not planned, to leave the household calendar alone); the clear button with text, the symbols without;
    - the "coming soon" notice above the bar in every area; the names of the symbols in the accessibility tree ("Recipe from a link", "Recipe from a photo", "Voice input", in German on the phone); TalkBack itself was not run;
    - found: while the keyboard opened, every bar stood about 230 dp above it for several seconds, because Android panned the window on top of the bars' own keyboard padding (no `windowSoftInputMode`); fixed with `adjustResize`;
    - found: the message after an update covered the recipe search; the areas now show the app's messages above their bars, each in its own queue; with adjustResize the login and editor screens make room for the keyboard themselves.

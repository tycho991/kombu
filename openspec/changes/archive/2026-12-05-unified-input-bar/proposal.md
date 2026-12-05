# Proposal

## Why

thumb-reach-layout moved the shopping field and the recipe search to the bottom of the screen, but the two fields still look different. The shopping field is a filled, fully rounded field. The recipe search is an outlined field. The plan has no field at the bottom at all, so planning a recipe there still means tapping a slot at the top of a day card. The maintainer asked for one input bar that looks the same in every area. It should also carry the symbols of functions that are planned but not built yet: voice input, a recipe from a link, and a recipe from a photo.

## What Changes

- **One look for the bottom input bar.**
  - The recipe search takes the look of the shopping field: a filled, fully rounded field without an underline, a symbol at its start, a hint, and its actions at the end, with 16 dp space at the sides and 8 dp above and below.
  - The plan gets the same bar. All three areas share one composable, so the look cannot drift apart again.
  - The suggestion list keeps its place directly above the field in every area.
  - The recipe search keeps its clear button. The shopping field keeps its add arrow.
- **Symbols for coming functions:**
  - a microphone for voice input in every area's bar;
  - in the recipe bar, also a link symbol (recipe from a link) and a camera (recipe from a photo).
  - The symbols are shown while the field is empty. Once the user types, they give way to the field's own action (add or clear), as in common messaging apps, so the text keeps its room.
  - Until a function exists, its symbol can be tapped. A tap shows a short notice "<function>: coming soon". Screen readers announce each symbol by the function's name.
- **Planning from the bottom of the plan.**
  - The plan area gets the bottom bar "Plan a recipe", on a plan the user may change.
  - Tapping it shows the likely recipes, the same ones as the recipe search: planned meals and cooking starts, a near date weighing more. Typing shows the recipes whose name matches.
  - Tapping a suggestion asks for the day and the slot with the dialog that planning from the recipe view already uses: today and dinner preset, days limited to the synced period, the recipe's own servings.
  - Afterwards a message names the meal and offers "Show", which switches the week view to the week of the planned day. Without a writable plan calendar, the existing refusal message offers to choose one.
  - A slot's "+" in a day card stays as it is.

Out of scope:
- the functions behind the new symbols: voice input, the recipe import from a link, and the recipe from a photo each get their own change later;
- free-text meals from the plan's bottom bar: the bar plans recipes only, free text stays in the slot's sheet;
- a setting to hide the symbols of coming functions;
- the fields of other screens: the editor, the item details, the meal sheet and the search inside the meal sheet keep their look;
- the suggestions themselves: their ranking, history and data stay as thumb-reach-layout built them.

Fixed decisions and design rules this change relies on:
- offline-first: the plan's suggestions come from the local copy, and planning works offline like planning from the recipe view;
- R1: what Kombu writes to CalDAV does not change; the plan bar writes the same meal as the recipe view;
- R2: no change is lost silently. The plan bar only adds meals and uses the existing refusal messages;
- R4: nothing personal in the repository; tests use invented recipes;
- R5: no user-visible text in code. The hints, the function names and the notice get new strings in English and German;
- R6: own identity. The bar follows Material 3's text field and icon button patterns. Symbols come from Material Symbols, like the existing ones.

No new dependency. The three new symbols (mic, link, photo camera) are vector drawables from Material Symbols, under the same Apache 2.0 license as the existing ones, which is compatible with GPL-3.0-or-later and needs no Google Play Services. No quality gate is loosened.

## Capabilities

### New Capabilities

- `input-bar`: the shared bottom input bar of the areas, covering its look, its place above the navigation bar and the keyboard, and the symbols of coming functions with their notice.

### Modified Capabilities

- `meal-plan`: two new requirements: "Recipe field at the bottom of the plan" (the bar and its suggestions) and "Planning a suggestion" (the day and slot dialog, the message and "Show"). "Planning from the recipe view" and "Adding a meal" stay unchanged.

`shopping-list` and `recipe-browsing` need no delta. Their bottom-field requirements ("Input field at the bottom", "Search field at the bottom", "Recipe suggestions") come from the open change thumb-reach-layout and stay true. The shared look and the symbols are owned by `input-bar`.

## Impact

- `app`:
  - a new shared composable for the bottom bar, extracted from `AddItemBar`'s field, with a leading symbol, a hint, trailing actions and the symbols of coming functions;
  - `AddItemBar` (shopping) and `SearchBar` in `RecipeListScreen` use it. The recipe list gets a snackbar host for the notice;
  - `PlanScreen` gets a bottom bar. `PlanViewModel` gets the recipe suggestions: the planned times per recipe (`MealRepository.recipeTimes()`) and the cooking starts, ranked by `recipeSuggestions` over the recipe choices it already has. A `PlanRecipeHost` on the plan screen asks for the day and slot, and "Show" calls `showWeekOf`;
  - `PlanEntry` creates a `PlanRecipeViewModel` like the recipe view does.
  - Three new drawables, and new strings in `values/` and `values-de/`.
- Tests: Robolectric tests for the shared look in all three areas, the symbols and their notice, the screen reader names, and planning from the plan's bar. Existing tests that look for the recipe search's outlined field are adapted.
- Device check on the Pixel with the maintainer's OK.
- No change to data, sync, the server or the pure Kotlin modules.
- It builds on thumb-reach-layout, which is still open (its device check 6.2 is pending). This change is archived after it.

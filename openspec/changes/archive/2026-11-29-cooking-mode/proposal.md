# Proposal

## Why

Cooking from a recipe is what Kombu is for. The recipe view shows a whole recipe at once, but at the stove you need one step at a time:

- in large type;
- with the screen staying on;
- with timers you can start from the step;
- with ingredients you can tick off.

This is the sixth of the seven v1 changes. It covers acceptance criteria A5 and A6 of v1:

- **A5:** the screen stays on, timers start from the steps, and ingredients can be ticked off.
- **A6:** scaling servings scales the ingredient lines and the quantities written into the steps, without changing the stored recipe.

The household's 67 recipes shape the design:

- They have 247 steps; 13 recipes have no steps at all.
- 68 steps state a duration in their text, almost always in minutes.
- 20 steps state several durations, and 20 state a range such as `10–15 Minuten`.
- No step uses a timer mark such as `⏱`, so timers must come from the plain text.
- 24 steps state a quantity with a unit, such as `200 g`.

Decided with the user for this change:

- **Timers:** a running timer keeps running when the user leaves Kombu or locks the phone. It shows its remaining time in a notification and rings when it ends.
- **Ranges:** a range such as `10–15 Minuten` starts a timer for the lower bound and shows the range; the timer can be extended.
- **Steps scale too:** quantities with a unit in the step text are scaled and highlighted, in cooking mode and in the recipe view.
- **One step per page:** a segmented progress bar sits at the top. An overview with the ingredients to tick off, the servings and the list of steps can be reached from any step with a swipe down.

## What Changes

- **`duration-parser`** gets `StepDurations`: it finds durations in free step text, in German and English. It handles:
  - minutes, hours and seconds with their common spellings;
  - decimals and fractions;
  - ranges, and a few word forms such as `eine halbe Stunde` and `half an hour`.

  Each finding carries its position in the text, so the step can show it.
- **`ingredient-parser`** gets `StepQuantities`: it finds `<quantity> <unit>` in free step text with the existing quantity notations and unit vocabulary, and writes the step text with those quantities scaled. Only quantities with a measuring unit are scaled. Counted items (`3 Eier`), temperatures, lengths and times stay as written.
- **`app`** gets the cooking mode, opened from a new "Cook" action in the recipe view:
  - an overview page and one page per step, with a segmented progress bar;
  - large type, and the screen stays on while cooking mode is open;
  - ingredients ticked off for the whole cooking session;
  - servings that start from the recipe view and can be changed in the overview;
  - timer buttons on each step for the durations found in its text, and a bar with the running timers on every page.
- **`app`** gets timers that keep running outside the app:
  - an exact alarm (`AlarmManager.setAlarmClock`) rings the timer's end through a notification on an alarm channel;
  - an ongoing notification counts down while the timer runs;
  - running timers are stored, so they survive leaving the app and the process being killed.

  The notification permission is asked when the first timer starts. Without it the timer still rings while cooking mode is open, and the app says so.
- **The recipe view** also shows the scaled quantities in its steps.
- New permissions in the manifest:
  - `POST_NOTIFICATIONS`;
  - `USE_EXACT_ALARM`, Android 13 and newer, granted at install;
  - `SCHEDULE_EXACT_ALARM` with `maxSdkVersion` 32.
- New strings in English and German.

Out of scope:

- Non-linear scaling, such as cooking water, salt for pasta water or frying oil (O30). Such quantities scale like all others.
- Scaling counted items in the step text.
- Timers that survive a reboot of the phone.
- Voice control.
- Marking steps as done.

The change relies on fixed decisions D7 (cooking mode) and D8 (offline-first: cooking needs no network), and on R5 (all texts, units and number formats from resources and the locale). It does not touch the stored recipe, so R2 is kept by design. No new dependencies; the pager, notifications, alarms and `keepScreenOn` come with the existing Compose and AndroidX libraries.

## Capabilities

### New Capabilities

- `cooking-mode`: the step-by-step cooking view with:
  - overview, pages and progress bar;
  - screen on, large type;
  - ticked-off ingredients and servings;
  - timers found in the step text, running in and outside the app, with notification and alarm.

### Modified Capabilities

- `ingredient-parsing`: adds finding and scaling quantities in free step text.
- `recipe-browsing`: "Scaled servings" also scales quantities in the steps, and "Recipe view" offers to start cooking mode.

## Impact

- **Modules:**
  - `duration-parser` and `ingredient-parser` (new public API, KDoc, JUnit 5 tests);
  - `app`: new package `ui/cooking`, timer receiver and notification channel, recipe view action and steps, Navigation 3 route `Cooking(localId, servings)`.
- **Manifest:** three permissions, one broadcast receiver. No foreground service.
- **Distribution:** `USE_EXACT_ALARM` is meant for alarm and timer apps. That fits a cooking timer, but a later Google Play release may have to justify it (O24).
- No quality gate is loosened.

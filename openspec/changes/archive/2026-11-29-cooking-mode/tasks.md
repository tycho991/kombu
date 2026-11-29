# Tasks

## 1. Text recognition (pure modules)

- [x] 1.1 Implement `StepDurations.find` and `StepDuration` in `duration-parser`, with KDoc and the grammar of design D1. Verify with JUnit 5 tests:
  - German and English minutes, hours and seconds in every listed spelling, glued and spaced;
  - decimals (`1,5 Std.`), fractions and mixed numbers (`1 1/2 Stunden`, `½ Stunde`);
  - ranges with `-`, `–`, `bis` and `to`, giving `min` and `max`;
  - compounds (`1 Std. 30 Min.`, `1 hour and 20 minutes`);
  - every word form;
  - several findings in one step, in order, with positions;
  - no findings for `180 Grad`, `2 cm`, `B12`, `Schritt2`, `Stufe 3`;
  - zero and more than 24 h dropped;
  - empty and random text never throwing.

  Use invented sentences shaped like the household's steps, no private recipe text. Keep the module's Kover thresholds (90 % lines, 80 % branches) and update `duration-parser/Module.md`.
- [x] 1.2 Add `IngredientUnit.isMeasure` and implement `StepQuantities.find`, `StepQuantities.display` and `ScaledText` in `ingredient-parser`, with KDoc (design D2). Verify with JUnit 5 tests:
  - the four scenarios of "Quantities in step text";
  - every measure unit, and that `4 Scheiben`, `2 Zehen`, `1 Dose`, `3 Eier`, `180 °C`, `20 Minuten` and `2 cm` are not found;
  - glued units and ranges;
  - a `ca.` before a quantity staying outside the replaced range;
  - highlight ranges matching the new text;
  - factor 1 writing `½`;
  - random text never throwing.

  Update `ingredient-parser/Module.md` and keep the Kover thresholds.

## 2. Recipe view (`app`)

- [x] 2.1 Show the steps of the recipe view with `StepQuantities.display` at the current factor, with the replaced quantities in bold (design D3, spec "Scaled servings"). Verify with view-model and Compose tests: `200 g Mehl unterrühren` reads `300 g Mehl unterrühren` at 6 of 4 servings, and a step without a measure stays as written.
- [x] 2.2 Add `Route.Cooking(localId, servings, step)` and the "Cook" action of the recipe view (design D3, spec "Recipe view", "Cooking mode starts from the recipe view"). Add the strings in English and German. Verify with Compose tests in both languages that the button exists for recipes with and without servings, and that tapping it pushes the cooking entry with the servings shown.

## 3. Cooking mode screen (`app`)

- [x] 3.1 Implement `CookingViewModel` with `servings`, `page`, `lastStep` and `ticked` in `SavedStateHandle` (design D4). Verify with view-model tests:
  - starting servings;
  - ticks surviving scaling and a recreated view model;
  - ticks cleared for a new session;
  - `lastStep` set by a return to the overview;
  - a recipe without steps;
  - a recipe deleted while open.
- [x] 3.2 Build the overview page: name, servings control, scaled ingredient lines with tick boxes, the step list opening a step, "continue with step N", and the "no steps" note (spec "Overview", "Ticking off ingredients"). Add the strings in English and German. Verify with Compose tests in both languages.
- [x] 3.3 Build the step pages:
  - a `HorizontalPager` with large type and scaled, highlighted quantities;
  - the segmented progress bar with tappable segments;
  - previous and next buttons;
  - swipe down to the overview through `nestedScroll`;
  - `keepScreenOn` on the root;
  - per-page scrolling for long text.

  See design D4 and spec "One step per page", "Screen stays on", "Scaled step text in cooking mode" and "Readable at a distance". Verify with Compose tests:
  - next and previous;
  - segment marking and taps;
  - swipe down with "continue with step N";
  - a long step scrolling before the swipe counts;
  - the keep-screen-on flag;
  - German and English;
  - a landscape configuration;
  - font scale 2.0.

## 4. Timers (`app`)

- [x] 4.1 Implement `CookingTimers` (design D5):
  - the timer model and its DataStore with kotlinx.serialization;
  - boot-count filtering;
  - start, pause, resume, extend, cancel and dismiss;
  - alarm clocks through `AlarmManagerCompat`, with the inexact fallback;
  - the two notification channels and the ongoing countdown notification.

  Declare `POST_NOTIFICATIONS`, `USE_EXACT_ALARM` and `SCHEDULE_EXACT_ALARM` (`maxSdkVersion="32"`). Wire it in `AppContainer`. Verify with Robolectric tests using `ShadowAlarmManager` and `ShadowNotificationManager` for every operation, reloading from storage, dropping timers of another boot, and the fallback.
- [x] 4.2 Implement `TimerAlarmReceiver` and the notification actions (dismiss, +1 min, +rest of range, pause, cancel) with `goAsync()`. The alarm notification uses the alarm channel, alarm sound, category `ALARM` and `FLAG_INSISTENT`. Add the strings in English and German. Verify with Robolectric tests that the receiver posts the alarm notification and that each action changes the stored timer, alarm and notification.
- [x] 4.3 Add the timer buttons on step pages from `StepDurations` and the bar of running timers on every page, with remaining time, pause, resume, extend, cancel and dismiss (spec "Timers from step text", "Running timers"). Verify with Compose tests in both languages:
  - buttons for each spec scenario of "Timers from step text";
  - two running timers;
  - an ended timer with "dismiss" and "+5 min" for a range.
- [x] 4.4 Ask for `POST_NOTIFICATIONS` at the first timer start on Android 13 and newer. Without it, play the alarm tone in the foreground when a timer ends and show the hint (spec "Notification permission for timers", design D5). Also show the hint when exact alarms fall back. Verify with Compose and Robolectric tests for granted, refused and the fallback.
- [x] 4.5 Open cooking mode at the step from a timer notification: `MainActivity` intent extras in `onCreate` and `onNewIntent`, and the back stack built by `KombuApp` (design D6). Verify with Robolectric tests for:
  - a cold start;
  - a new intent while running;
  - the entry already on top;
  - a deleted recipe.

## 5. Docs and verification

- [x] 5.1 Document cooking mode in `README.md`:
  - start, pages, swipe down, ticks;
  - timers, notifications and the permission;
  - that timers do not survive a reboot;
  - the battery-saver note.

  Update the status in the README.
- [x] 5.2 Emulator test against the local test Nextcloud with invented recipes (design Test strategy):
  - screen on past a 15-second timeout;
  - a timer ringing on a locked screen;
  - a timer ringing after `am kill` and the notification opening the step;
  - refused notification permission;
  - landscape;
  - the largest font;
  - German and English.

  Record the result without server details.

  Result (2026-11-29, Android 16 emulator, debug build of `9e0c23b` plus a local trust anchor for the test certificate, local Nextcloud 31 with Cookbook 0.11.12, an invented recipe with 1-minute timers):
  - the first timer asked for the notification permission; after "Don't allow" the hint showed, and the ended timer rang in the app with an alarm-usage player until "Dismiss" stopped it;
  - with a 15-second screen timeout, cooking mode held the screen (`mHoldScreenWindow` was Kombu's window after 25 s) and released it once left;
  - with the permission granted, a timer counted down in a silent notification, ended on a locked, sleeping screen with an exact `RTC_WAKEUP` alarm clock, and rang through an `INSISTENT` notification on the alarm channel until dismissed from it;
  - after `am kill` the alarm restarted the process and rang on time, and tapping the notification opened cooking mode at step 2 above the recipe view;
  - landscape in English and the largest font size (2.0) stayed readable, with timer buttons wrapping.

- [x] 5.3 Push and confirm that CI is green. Verify that `openspec validate cooking-mode --strict` passes.
- [x] 5.4 Phone test by the user: cook one real recipe in cooking mode with a timer and a locked phone.

  Result (2026-11-29, Pixel 8, debug build `247b4d1`): the user reported that cooking mode works.

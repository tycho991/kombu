# Design

## Context

**Recipe view.** `RecipeDetailViewModel` already scales ingredient lines. The chosen servings live in its `SavedStateHandle`, and `IngredientParser` with `displayText(locale, factor)` does the scaling. Steps come from `RecipeFields.read(recipe).steps`, as plain strings with sections flattened. The view shows them unchanged.

**Parsers.**

- `ingredient-parser` knows quantity notations: integers, decimals, ASCII and Unicode fractions, mixed numbers and ranges. Its `QuantityReader.read(text, start)` and `UnitVocabulary.find` are internal and work only at the start of a line.
- `duration-parser` only parses ISO 8601 durations.

**Navigation.** Navigation 3 routes are in `Route.kt`. `KombuApp` wires them, and the detail entry is `RecipeDetailEntry`.

**Manifest.** It only declares `INTERNET`. WorkManager's own receivers come through manifest merging.

**What the household's steps look like.** 247 steps in 67 recipes, 13 recipes without any:

- 68 steps contain a duration, almost always in minutes; 20 have several, and 20 have a range.
- No step has a `⏱` mark.
- 24 steps contain a quantity with a unit.

**Libraries.** Compose UI 1.12 has `Modifier.keepScreenOn()`, and Compose Foundation has `HorizontalPager`. AndroidX Core has `NotificationCompat` and `AlarmManagerCompat`. Nothing new is needed.

## Goals / Non-Goals

**Goals:**

- Cooking mode as specified in `cooking-mode`, from the recipe view, fully offline.
- Timers found in the step text, which keep running and ring outside the app and after the process was killed.
- Quantities with a measuring unit scaled in steps, in cooking mode and in the recipe view.

**Non-Goals:**

- Non-linear scaling (O30).
- Scaling counted items in steps.
- Timers across a reboot.
- Voice control.
- Ticking off steps.
- Showing the timer on the lock screen beyond the notification. There is no full-screen intent: Android 14 restricts it to calling and alarm-clock apps.

## Decisions

### D1 `StepDurations` in `duration-parser`

`StepDurations.find(text): List<StepDuration>` returns findings in text order. A `StepDuration` has:

- `start` and `end` in the text;
- `min: Duration`;
- `max: Duration?`, set for a range;
- `text`, as written.

The grammar is case-insensitive:

- **number:**
  - an integer;
  - a decimal with `,` or `.`;
  - `a/b`;
  - a mixed number `1 1/2`;
  - `½`, `¼` and `¾`, alone or after an integer.
- **range:** `number (-|–|bis|to) number`, with a unit only after the second number, as in `10–15 Min.`.
- **unit:**
  - seconds: `Sek.`, `Sekunde(n)`, `sec`, `secs`, `second(s)`;
  - minutes: `Min.`, `min`, `mins`, `Minute(n)`, `minute(s)`;
  - hours: `Std.`, `Stunde(n)`, `h`, `hr(s)`, `hour(s)`.

  The unit follows the number, with or without a space, and must end at a word boundary. A bare `s` is not a unit.
- **Compound:** an hours finding directly followed by a minutes finding becomes one duration, joined by a space, a comma, `und` or `and`. So `1 Std. 30 Min.` is 1 h 30 min, and the Claude card's timer form `2h, 30 Min.` is 2 h 30 min.
- **Word forms:** `eine Stunde`, `einer Stunde`, `eine halbe Stunde`, `einer halben Stunde`, `eine Viertelstunde`, `an hour`, `one hour`, `half an hour` and `a quarter of an hour`.
- **Boundaries:** a number must not follow a letter or a digit, so `B12` and `Schritt2` do not count.

Durations of zero, or longer than 24 h, are dropped. The function never throws, and its tests are plain JUnit 5 in the module.

The timer button shows `text` as written in the step, without translating it. A timer's remaining time is formatted with the app's duration strings, as in `RecipeTimeText`.

### D2 `StepQuantities` in `ingredient-parser`

`StepQuantities.find(text): List<StepQuantity>` returns findings in text order. A `StepQuantity` has `start`, `end`, `amount`, `unit` and `unitText`. `StepQuantities.display(text, factor, locale): ScaledText` returns the new text plus the ranges of the replaced quantities, for highlighting.

The search tries every position where a number starts at a word boundary:

1. It reads the quantity with the existing `QuantityReader`, ranges included.
2. It reads the unit with `UnitVocabulary`, glued or after a space.
3. It keeps the finding only if the unit is a **measure**.

`IngredientUnit.isMeasure` is new:

- mass and volume: g, kg, mg, ml, cl, l, oz, lb, cup, pint, quart, gallon;
- spoons: EL, TL, coffee spoon;
- pinch, dash and drop.

Pieces, slices, cloves, bunches, sprigs, cans and packages are not measures. "In 4 Scheiben schneiden" must not become 8 slices.

The quantity is displayed with `QuantityStyle.of(unit)` as in ingredient lines, and its spacing to the unit is kept. Like ingredient lines, a step is formatted at factor 1 too, so `1/2 TL` reads `½ TL` everywhere. `approximate` marks such as `ca.` stay outside the replaced range.

### D3 Recipe view

- `RecipeDetailUiState.Shown` gets `steps: List<ScaledText>`, computed with the same factor as the ingredients.
- `RecipeDetailContent` shows the replaced ranges in bold through an `AnnotatedString`.
- A "Cook" extended floating action button is always visible while the recipe is shown, also while scrolling. It carries its label as content description, because Material 3 keeps the text out of the merged semantics (task 4.5 of recipe-browse-edit). It pushes `Route.Cooking(localId, servings)` with the servings currently shown. The content ends with room below its last line, so that the button never covers it. The navigation wiring follows with the cooking screen (task 3.2), so that the button never leads to a missing entry.

### D4 Cooking mode screen

`Route.Cooking(localId: Long, servings: Int?, step: Int? = null)`. `step` is set by a timer notification.

`CookingViewModel(localId, recipes, timers, saved, locale)` keeps in `SavedStateHandle`:

- `servings`, starting from the route;
- `page`;
- `lastStep`;
- `ticked`, the indices of the ingredient lines.

The ticks therefore survive rotation and process death and are lost when the entry leaves the back stack (spec "Ticking off ingredients"). Ingredients are matched by index, not by text, so a tick stays on the line when it is rescaled.

Layout:

- A `HorizontalPager` with `1 + steps.size` pages. Page 0 is the overview.
- Above the pager is the progress bar: one `weight(1f)` segment per step, 6 dp high, 4 dp apart. The current and earlier steps are filled. The row is 48 dp high, so tapping a segment meets the touch target size, and a tap opens that step.
- Below the pager are "previous" and "next" buttons and the bar of running timers.
- **Swipe down:** a step page wraps its scrolling column in a `nestedScroll` connection. A downward drag that the column does not consume, because it is at its top, past 72 dp, animates the pager to page 0 and stores `lastStep`.
- The overview shows "Continue with step N" while `lastStep` is set (spec scenario "Back to the overview").
- Step text uses `headlineSmall`, and ingredient lines in the overview use `titleLarge`. Both are in sp, so they follow the system font size, and each page scrolls on its own.
- `Modifier.keepScreenOn()` sits on the root of the cooking screen, so the flag lives exactly as long as the screen is shown (spec "Screen stays on").
- A recipe without steps gets the overview only, no progress bar, and a "no steps" note.

### D5 Timers

`CookingTimers` lives in `app`, wired in `AppContainer`. It owns the running timers and is the single place that schedules alarms and posts notifications. A timer has:

- `id`, `localId`, `recipeName`, `step`, `label` (the found text);
- `endsAt`, wall-clock milliseconds while running;
- `remaining`, while paused;
- `extension`, the rest of a range (`max − min`), `null` without range;
- `bootCount`.

**Storage.** A DataStore (`timers`) stores the timers as a JSON list with kotlinx.serialization, so they survive process death. On start, timers from another boot (`Settings.Global.BOOT_COUNT`) are dropped, because their alarms no longer exist after a reboot (Non-Goal).

**Alarm.** `AlarmManagerCompat.setAlarmClock(endsAt, showIntent, operation)`:

- `operation` is a broadcast to `TimerAlarmReceiver`;
- `showIntent` opens `MainActivity` with `localId` and `step`.

An alarm clock is exact and fires in Doze. It needs `USE_EXACT_ALARM` on Android 13 and newer, granted at install, and `SCHEDULE_EXACT_ALARM` on Android 12, granted by default there (declared with `maxSdkVersion="32"`). Before Android 12 no permission is needed. If `canScheduleExactAlarms()` is false anyway, the timer uses `setAndAllowWhileIdle`, and cooking mode says that it may ring late.

**Notifications.** There are two channels:

- `timers_running`, low importance and silent. It carries one ongoing notification per running timer: a countdown chronometer (`setUsesChronometer`, `setChronometerCountDown`, `setWhen(endsAt)`), recipe and step as text, and actions "pause" and "cancel". The content intent opens cooking mode at the step.
- `timers_alarm`, high importance. Its sound is the default alarm tone with `USAGE_ALARM`, so it rings in "do not disturb" alarm mode and at alarm volume. It vibrates, has category `ALARM` and `FLAG_INSISTENT`, so it rings until dismissed. Its actions are "dismiss", "+1 min" and, with a range, "+N min".

`TimerAlarmReceiver` and the notification actions call `CookingTimers` through `goAsync()`. The receiver is not exported.

**In the app.** Cooking mode collects `CookingTimers.timers` and ticks once per second while shown. An ended timer shows "dismiss" and the extend actions.

**Without notification permission.** On Android 13 and newer, starting the first timer asks for `POST_NOTIFICATIONS` (spec "Notification permission for timers"). Without it, `CookingTimers` still schedules the alarm, but no notification can show. When a timer has ended and cooking mode is in the foreground, the screen plays the alarm tone itself with a `Ringtone` on `USAGE_ALARM` and stops it on "dismiss". A hint in the timer bar says that timers cannot ring outside the app.

**No foreground service.** The alarm clock wakes the receiver at the end, and the ongoing notification's chronometer counts down on its own. Nothing has to run in between, so no service type has to be declared or justified.

### D6 Notification links

`MainActivity` reads `localId` and `step` from its intent, in `onCreate` and `onNewIntent`. When signed in, `KombuApp` pushes `RecipeDetail(localId)` and `Cooking(localId, null, step)` onto the back stack, unless the top already is that cooking entry. A recipe that no longer exists only opens the list.

### Offline behaviour and failure modes

Cooking mode reads only the local copy and talks to no server, so it works the same offline (spec "Cooking offline"). Failure modes:

- **Recipe deleted by a sync while cooking:** cooking mode closes as the recipe view does, and its timers keep their stored recipe name and still ring.
- **Process killed:** the alarm still fires, because AlarmManager holds it. Opening cooking mode shows the stored timers, ended ones as ended.
- **Phone rebooted:** stored timers from the old boot are dropped. The user sees no timer, and nothing rings (Non-Goal, said in the README).
- **Exact alarms not allowed:** the fallback rings late, with a hint.
- **Notifications off or the channel muted:** as without permission, Kombu rings only in the foreground.

## Test strategy

**JVM, pure modules** (JUnit 5; the 90 % line and 80 % branch thresholds of pure modules apply).

- `StepDurations`, each grammar rule with German and English cases:
  - the household's step patterns, as invented sentences of the same shape (no private recipe text);
  - ranges with `-`, `–`, `bis` and `to`;
  - compounds;
  - every word form;
  - decimals and fractions;
  - boundaries (`B12`, `Schritt2`, `180 Grad`, `2 cm`);
  - more than 24 h;
  - empty and random text, which never throws.
- `StepQuantities`:
  - the four spec scenarios;
  - glued units;
  - ranges;
  - `ca.`;
  - every measure unit, and that non-measure units (`4 Scheiben`, `2 Zehen`, `1 Dose`) are not found;
  - factor 1 formatting.

**JVM, `app`** (Robolectric):

- `CookingViewModel`:
  - starting servings;
  - ticks surviving scaling and a new view model from the same `SavedStateHandle`;
  - ticks cleared for a new handle;
  - `lastStep`;
  - a recipe without steps;
  - a recipe deleted while open.
- Compose tests in English and German:
  - overview with ticks and the step list;
  - one page per step with number and text;
  - segments marked and tappable;
  - next and previous;
  - swipe down to the overview and "continue with step N";
  - timer buttons for found durations, ranges labelled;
  - the timer bar with two timers;
  - the "cannot ring outside the app" hint;
  - "keep screen on" checked through the view's `keepScreenOn` flag.
- `CookingTimers`, with Robolectric's `ShadowAlarmManager` and `ShadowNotificationManager`:
  - an alarm clock at `endsAt`, and the ongoing notification;
  - pause cancels the alarm and resume schedules it again;
  - extend;
  - cancel removes alarm and notification;
  - the receiver posts the alarm notification on the alarm channel with `FLAG_INSISTENT`;
  - stored timers reload, and timers of another boot count are dropped;
  - the fallback without exact alarms.
- Recipe view: scaled and highlighted step quantities, the "Cook" button with the current servings, and `MainActivity` intent extras leading to the cooking entry.

**Emulator** (local test Nextcloud with invented recipes):

- the screen stays on past a 15-second screen timeout (`settings put system screen_off_timeout 15000`);
- a timer rings on a locked screen;
- a timer rings after `am kill`, and the notification opens the step;
- refused notification permission;
- landscape;
- the largest font size;
- German and English.

**Phone, by the user:** cooking one real recipe.

The `app` module stays above its 70 % line threshold. Its new code is mostly view models, timers and composables covered above.

## Risks / Trade-offs

- **`USE_EXACT_ALARM` on Google Play:** Play allows it only for alarm and timer apps. A cooking timer is a timer, but the Play listing may need a declaration (O24). For APK and F-Droid distribution it is unproblematic. Alternative rejected: `SCHEDULE_EXACT_ALARM` on Android 14, where it is denied by default and the user would have to grant it in the settings.
- **Battery savers of some vendors** may delay alarms or kill notifications. Alarm clocks are the most robust option Android has. The README's troubleshooting tells users to exempt Kombu.
- **False timers or false quantities in steps:** the grammars are conservative (measures only, word boundaries, a short word-form list) and tested against invented sentences shaped like the household's. A wrong finding only adds a button or scales one number in the view, never the stored recipe.
- **Thin segments for long recipes:** with 20 steps on a phone, each segment is about 14 dp wide. Taps still hit a 48 dp row, and the step number is shown on the page.
- **Swipe down against scrolling:** a long step scrolls first. Only an overscroll at the top returns to the overview, and the next and previous buttons always work.

# cooking-mode Specification

## Purpose

Lets the user cook from a recipe step by step at the stove, also without network: one step per page in large type with the screen kept on, ingredients to tick off, scaled servings, and timers taken from the step text that keep running when the user leaves the app.

## Requirements

### Requirement: Cooking mode starts from the recipe view
The recipe view SHALL offer to start cooking mode for the recipe. Cooking mode SHALL start on its overview with the servings the recipe view showed. Leaving cooking mode SHALL return to the recipe view. Cooking mode SHALL NOT change the stored recipe and SHALL work without network.

#### Scenario: Start with scaled servings
- **WHEN** the user sets 6 servings in the recipe view of a recipe for 4 and starts cooking mode
- **THEN** cooking mode opens on its overview with 6 servings

#### Scenario: Cooking offline
- **WHEN** the device has no network and the user starts cooking mode
- **THEN** every page, image and timer works

### Requirement: Overview
The overview SHALL show the recipe name, the servings control when the recipe states its servings, the ingredient lines scaled to the chosen servings with a tick box each, and the list of steps. Tapping a step SHALL open its page. A recipe without steps SHALL show the overview only, with a note that it has no steps.

#### Scenario: Jump to a step
- **WHEN** the user taps the third step in the overview
- **THEN** the page of the third step opens

#### Scenario: Recipe without steps
- **WHEN** the user starts cooking mode for a recipe without steps
- **THEN** the overview shows the ingredients and says that the recipe has no steps, and no step pages exist

### Requirement: One step per page
Each step SHALL have its own page with its number and text in large type. The user SHALL move between pages by swiping sideways and with next and previous buttons. A segmented progress bar SHALL show one segment per step and mark the current one; tapping a segment SHALL open that step. A swipe down on a step page SHALL return to the overview.

#### Scenario: Next step
- **WHEN** the user is on step 2 of 5 and taps "next"
- **THEN** step 3 is shown and the third of five segments is marked

#### Scenario: Back to the overview
- **WHEN** the user swipes down on any step page
- **THEN** the overview is shown, and it offers to continue with the step that was open before

### Requirement: Screen stays on
While cooking mode is in the foreground the screen SHALL NOT turn off by itself. After leaving cooking mode the system's screen timeout SHALL apply again.

#### Scenario: Waiting at the stove
- **WHEN** cooking mode stays open longer than the screen timeout without a touch
- **THEN** the screen stays on

### Requirement: Ticking off ingredients
The user SHALL be able to tick off and untick each ingredient line in the overview. Ticked lines SHALL be shown as done. The ticks SHALL survive moving between pages, rotating the device, changing the servings and the process being killed while cooking mode is open, and SHALL be cleared when the user leaves cooking mode.

#### Scenario: Tick survives scaling
- **WHEN** the user ticks `200 g Mehl` and then changes the servings
- **THEN** the scaled line is still ticked

#### Scenario: New cooking session
- **WHEN** the user leaves cooking mode and starts it again for the same recipe
- **THEN** no ingredient is ticked

### Requirement: Scaled step text in cooking mode
Step pages SHALL show quantities in the step text scaled to the chosen servings, highlighted, as described in "Quantities in step text" of the ingredient-parsing capability.

#### Scenario: Scaled quantity in a step
- **WHEN** a recipe for 2 servings has the step `200 g Mehl unterrühren` and cooking mode shows 4 servings
- **THEN** the step page shows `400 g Mehl unterrühren` with `400 g` highlighted

### Requirement: Timers from step text
A step page SHALL offer a timer button for each duration found in its text, labelled in the units of the app language. Durations SHALL be found in German and English for seconds, minutes and hours, written with digits, decimals, fractions or as a range, and for a few common word forms. A range SHALL start a timer for its lower bound, and its button SHALL show the range. Other text SHALL get no timer.

#### Scenario: Minutes in German
- **WHEN** a step reads `Die Zwiebeln 5 Minuten anbraten.`
- **THEN** the page offers a timer button for 5 minutes

#### Scenario: Range
- **WHEN** a step reads `10–15 Min. köcheln lassen`
- **THEN** its button shows `10–15 Min.` and starts a timer for 10 minutes

#### Scenario: Several durations
- **WHEN** a step reads `1 Stunde gehen lassen, dann 25 Minuten backen`
- **THEN** the page offers two timer buttons, 1 hour and 25 minutes

#### Scenario: Word forms
- **WHEN** steps read `eine halbe Stunde ruhen lassen`, `nach einer Stunde wenden` and `bake for half an hour`
- **THEN** their pages offer timer buttons for 30 minutes, 1 hour and 30 minutes

#### Scenario: Decimal hours
- **WHEN** a step reads `1,5 Std. schmoren`
- **THEN** the page offers a timer button for 1 hour 30 minutes

#### Scenario: No duration
- **WHEN** a step reads `Bei 180 Grad in den Ofen schieben`
- **THEN** the page offers no timer button

### Requirement: Running timers
Several timers SHALL be able to run at once. Every page of cooking mode SHALL show the running timers with their step, remaining time, and actions to pause, resume, extend by the remaining part of a range or by one minute, and cancel. A timer that ends SHALL ring until the user dismisses it.

#### Scenario: Two timers
- **WHEN** the user starts the timer of step 2 and then the timer of step 4
- **THEN** both are shown with their remaining times on every page

#### Scenario: Extend a range
- **WHEN** the 10-minute timer of a `10–15 Min.` step ends
- **THEN** the user can dismiss it or extend it by 5 minutes

### Requirement: Timers outside the app
A running timer SHALL keep running when the user leaves cooking mode, leaves Kombu or locks the phone, and when the system ends the app's process. While it runs, a notification SHALL show the recipe, the step and the remaining time and SHALL open cooking mode at that step. When it ends, Kombu SHALL ring through an alarm notification, also on a locked phone, until the user dismisses it.

#### Scenario: Locked phone
- **WHEN** a 10-minute timer runs and the user locks the phone
- **THEN** the phone rings after 10 minutes, and the notification opens cooking mode at that step

#### Scenario: Process ended
- **WHEN** the system ends Kombu's process while a timer runs
- **THEN** the timer still rings on time, and opening cooking mode shows it as running or ended

### Requirement: Notification permission for timers
Kombu SHALL ask for the notification permission when the user starts the first timer and the permission is not granted. Without it, a timer SHALL still ring while cooking mode is open, and cooking mode SHALL say that timers cannot ring outside the app.

#### Scenario: Notifications refused
- **WHEN** the user refuses the notification permission and starts a timer
- **THEN** the timer rings while cooking mode is open, and cooking mode says that timers cannot ring outside the app

#### Scenario: Permission already granted
- **WHEN** the permission is already granted and the user starts a timer
- **THEN** Kombu asks nothing and the timer starts

### Requirement: Readable at a distance
Cooking mode SHALL show step text, ingredients and timers in a type size larger than the recipe view, follow the system font size, and work in German and English in portrait and landscape.

#### Scenario: Large system font
- **WHEN** the system font size is set to the largest value
- **THEN** a long step stays fully readable by scrolling within its page

# Proposal

## Why

navigation-guards made every tap act only on the screen on top. Two navigation paths without a tap were left out of that change. The review of v0.2.0-dev.20 found that both can still put the app into a state the user never chose:

- A link from outside can add a screen that is already on the back stack. For example: the user leaves cooking mode while a timer runs, so the recipe view is on top. A tap on the timer's notification then adds that recipe view a second time, with cooking mode above it. Navigation 3 keeps each screen's saved state and view models under its key, so two equal keys share or clear each other's state. Back then shows the same screen twice.
- A link import the user has already left can still open its result. If the result arrives while the import slides out after system back, the editor or the recipe view opens on top of the screen the user went back to.

## What Changes

- Links from outside the app never put a second equal screen on the back stack. This covers:
  - a timer notification;
  - shared text;
  - a shared link;
  - the result of a link import.
- A timer notification opens cooking mode directly above the recipe view when that recipe's view is already on top. It no longer adds a second recipe view.
- A recipe view or cooking mode that a link opens is a screen of its own, with an attempt in its key like the link import's, so it shares no state with an equal screen further down. Nothing further down moves.
- Every shared text, and every draft a link import hands to the editor, opens its own editor. An earlier editor stays below it with its edits, because Kombu never discards edits silently (R2).
- A link import that is no longer on the back stack opens no screen and shows no message when its result arrives. A recipe that Cookbook already stored arrives with the next sync, as for a link shared again (recipe-from-link).
- Out of scope:
  - taps, which navigation-guards already covers;
  - two cooking modes for the same recipe with different steps. These are different keys, so their state does not collide. Which one a notification should reuse is a separate question;
  - the system back gesture;
  - changes to the look of any screen.

## Capabilities

### New Capabilities
None.

### Modified Capabilities
- `navigation` (introduced by navigation-guards, still in progress): four added requirements. Links from outside never open a screen twice, they leave the screens below in place, every shared draft opens its own editor, and a link import that was left opens nothing. They are written as ADDED requirements so that they do not depend on the wording of navigation-guards. That change has to be archived first, so that the main spec exists.

## Impact

- App module only, navigation wiring:
  - `ui/navigation/BackStack.kt`: helpers for the recipe view and cooking mode opened from outside;
  - `KombuApp.kt`: `openCooking` and the shared-text link;
  - `LinkImportEntry.kt`: the results;
  - `ui/navigation/Route.kt`: an `attempt` on `RecipeEditor`, `RecipeDetail` and `Cooking`, as `LinkImport` already has.
- Route keys are saved with the back stack. The new fields have a default, so a back stack saved by an older version still restores.
- No data, sync or client changes. No new strings. No new dependency.
- Relies on R2: an editor with edits is never closed to make room for a new one.
- Apply after navigation-guards is archived.

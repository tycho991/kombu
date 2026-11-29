# Tasks

## 1. Parser (`recipe-import`)

- [x] 1.1 Set up `recipe-import` with `api(project(":cookbook-client"))` and the `duration-parser` and `ingredient-parser` dependencies. Add `RecipeImport`, `ImportedRecipe` and `ImportNote` with KDoc, and read cards as in design D1-D3. Verify with JUnit 5 tests on invented German and English cards for every card scenario of the spec:
  - the metadata line with all fields, hours, unreadable values, unknown keys and missing fields;
  - bullets and headings in the ingredient list;
  - `1.` and `1)` steps, continued lines, and timer marks at the end and on their own line;
  - heading cases and colons;
  - notes left out with `NOTES_LEFT_OUT`.

  No private recipe text goes into the tests.
- [x] 1.2 Add the fallback of design D4 and the servings phrases. Verify with tests for:
  - the plain-answer scenario;
  - each servings phrase in German and English;
  - `SERVINGS_MISSING`;
  - a single sentence giving `LITTLE_FOUND`;
  - empty and random text never throwing.

  Keep the module's Kover thresholds (90 % lines, 80 % branches) and update `recipe-import/Module.md`.

## 2. Share target and editor (`app`)

- [x] 2.1 Replace `CookingLink` by the sealed `AppLink` with `Cooking` and `Import` (design D5). Add the `SEND` `text/plain` intent filter, and read `EXTRA_TEXT` in `MainActivity` on a first start and in `onNewIntent`, ignoring blank text and cutting at 20,000 characters. Verify with Robolectric tests:
  - links from send intents (text, blank, cut) and from timer intents;
  - the existing cooking link tests still passing.
- [x] 2.2 Add `sharedText` to `Route.RecipeEditor` and `RecipeEditorViewModel`. Parse it on the first open, store the import notes in `SavedStateHandle`, and expose them in `EditorUiState` (design D6). Make `KombuApp` push the editor for an import link. Verify with tests:
  - the filled form and the notes;
  - a recreated view model keeping both;
  - saving creating a new recipe with the card's fields, marked "not uploaded yet";
  - discarding after the "unsaved changes" question creating none;
  - a share before login opening the editor after it.
- [x] 2.3 Show the import notes in a card above the editor's fields, with the strings in English and German (spec "Import notes in the editor"). Verify with Compose tests in both languages for the general note, "no servings found", "notes were not imported" and "little recognised", and that a recipe typed in shows none.

## 3. Docs and verification

- [x] 3.1 Document the import in `README.md`:
  - sharing to Kombu;
  - the card format with a neutral English example and the metadata keys;
  - what the fallback reads;
  - that notes are left out;
  - that nothing is saved before review.

  Update the status. Run `./gradlew check` and `openspec validate recipe-share-import --strict`, push, and confirm that CI is green.
- [x] 3.2 Emulator test against the local test Nextcloud:
  - share an invented card with `am start -a android.intent.action.SEND`;
  - check every field and the notes in the editor;
  - save, sync, and check the recipe on the server with the timer brackets in its steps;
  - share while signed out and after login;
  - share a plain sentence.

  Record the result without server details.

  Result (2026-11-29, Android 16 emulator, debug build plus a local trust anchor for the test certificate, local Nextcloud 31 with Cookbook 0.11.12, an invented card):
  - a shared card filled every field: name, description without the metadata line, 2 servings, category, three keywords, the three times, four ingredient lines without bullets, and four steps with `(5 Min.)` and `(25 Min.)` from the timer marks;
  - the editor said to check the draft and that the notes were left out;
  - after saving and a sync, the server had every field as shown, with the timer brackets in the steps and no notes;
  - a plain sentence opened the editor with "no servings" and "little recognised";
  - a card shared while signed out opened in the editor right after the login.

  The test found that a second share to a running Kombu was lost: a task started by a share has that share as its root intent, and Android only brought the task to the front for the next, intent-equal share. `MainActivity` is now `singleTask` (design D5). The second share then opened its draft, and a timer notification still opened its step.

- [x] 3.3 Phone test by the user: share one recipe card from the assistant app to Kombu, check and save it.

  Result (2026-11-29, Pixel 8, debug build `247b4d1`): the user shared a card from the assistant app and reported that the import works.

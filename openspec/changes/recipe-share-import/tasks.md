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

- [ ] 3.1 Document the import in `README.md`:
  - sharing to Kombu;
  - the card format with a neutral English example and the metadata keys;
  - what the fallback reads;
  - that notes are left out;
  - that nothing is saved before review.

  Update the status. Run `./gradlew check` and `openspec validate recipe-share-import --strict`, push, and confirm that CI is green.
- [ ] 3.2 Emulator test against the local test Nextcloud:
  - share an invented card with `am start -a android.intent.action.SEND`;
  - check every field and the notes in the editor;
  - save, sync, and check the recipe on the server with the timer brackets in its steps;
  - share while signed out and after login;
  - share a plain sentence.

  Record the result without server details.
- [ ] 3.3 Phone test by the user: share one recipe card from the assistant app to Kombu, check and save it.

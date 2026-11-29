# Proposal

## Why

The household writes new recipes with an AI assistant app. Each answer is a recipe card, and the app shares it as plain text. Typing that text into Kombu's editor field by field is slow and error-prone. This is the last of the seven v1 changes. It covers acceptance criterion A4: a shared recipe card is imported completely with its template, and the core fields are imported without it (R7).

The card format comes from the household's prompt template, which the assistant follows:

- **Title:** the first line.
- **Description:** a paragraph that starts with a metadata line in square brackets: `[Portionen: 2 · Kategorie: Hauptgericht · Stichwörter: italienisch, hähnchen, parmesan · Vorbereitung: 15 Min. · Zubereitung: 21 Min. · Gesamt: 41 Min.]`.
- **Sections:** `ZUTATEN` with lines such as `• 500 g Hähnchenbrustfilets (ca. 2 Stück)`, `SCHRITTE` with numbered steps that may end in a timer mark such as `⏱ 10 Min.`, and `NOTIZEN`.

Decided with the user for this change:

- **Format:** the user shares recipes only in this format. Text without it gets the best-effort fallback that R7 requires, kept small.
- **Timer marks** become plain text in brackets: `… vorheizen. ⏱ 3 Min.` is stored as `… vorheizen. (3 Min.)`. Cookbook has no timer field, the web interface reads it naturally, and cooking mode offers the timer.
- **Servings** without a metadata line come from phrases such as `für 4 Personen`, `4 Portionen` or `serves 4`. Without such a phrase they stay empty, and the editor says so (O27).
- **No URL import in v1** (O12). Importing from a link through Cookbook's own import comes after v1.

## What Changes

- **`recipe-import`** (pure Kotlin) gets `RecipeImport.parse(text): ImportedRecipe`. It returns `RecipeValues` for the editor and hints about what it could not find. It reads:
  - the card in German and in its English form (`Servings`, `Category`, `Keywords`, `Prep`, `Cook`, `Total`; `INGREDIENTS`, `STEPS`, `NOTES`);
  - the metadata line, with times through `duration-parser`;
  - ingredient lines without their bullets, and section headings within the ingredients;
  - numbered steps, continued lines and timer marks;
  - dropping the notes (D21).

  Text without the card's sections falls back to the title from the first line, bulleted or measured lines as ingredients, numbered lines as steps, and a servings phrase.
- **`app`** becomes a share target for plain text (`ACTION_SEND`, `text/plain`). Sharing a recipe opens the editor for a new recipe, filled in from the text, with a note to check it before saving. Nothing is stored until the user saves (spec "Create a recipe"). A share that arrives while signed out waits until the user has signed in. Text without a recognisable recipe opens the editor with what the fallback found, and says that it found little.
- **The editor** shows the import notes: "imported, please check", "no servings found" and "notes were left out".
- New strings in English and German. The README describes the import and the template format, without the household's own template text.

Out of scope:

- Importing from a URL (O12) and from files or images.
- Importing several recipes at once.
- Uploading the shared recipe without review.
- Keeping the notes.

The change relies on R7 (import degrades gracefully), R5 (texts from resources) and R2: an import only creates a new recipe after the user saves, and changes nothing that exists. No new dependencies: `recipe-import` uses `cookbook-client`, `duration-parser` and `ingredient-parser`, all modules of this repository.

## Capabilities

### New Capabilities

- `recipe-import`: reading a shared recipe card or other recipe text into the fields of a new recipe, and the share target that opens it in the editor for review.

### Modified Capabilities

- `recipe-editing`: "Create a recipe" also starts from an imported draft, with the import notes, and saving it works as for a recipe typed in.

## Impact

- `recipe-import`: new public API with KDoc and JUnit 5 tests on invented recipes shaped like the household's cards. No private recipe text goes into the repository.
- `app`:
  - the manifest's share intent filter on `MainActivity`;
  - `MainActivity` and `KombuApp`, whose cooking link becomes a general app link;
  - `Route.RecipeEditor` with an optional shared text;
  - `RecipeEditorViewModel` starting from the parsed draft, and the editor's import notes.
- No quality gate is loosened.

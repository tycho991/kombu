# Design

## Context

- **`recipe-import`** exists as an empty pure-Kotlin module with a `Module.md`. The JVM convention applies: JUnit 5, and Kover with 90 % lines and 80 % branches.
- **The editor** builds its form from `RecipeValues` (`EditorForm.of`) and treats a non-blank form of a new recipe as unsaved changes. Leaving therefore asks before discarding (spec "Unsaved changes"). `RecipeEditorViewModel.open()` reads the recipe, or nothing for a new one, into `SavedStateHandle` keys `opened` and `form`.
- **The pieces the import needs already exist:**
  - `RecipeValues` and `RecipeTime` in `cookbook-client`;
  - `StepDurations` in `duration-parser`, which reads `15 Min.`, `1 Std. 20 Min.` and `2h, 30 Min.`;
  - `IngredientParser` in `ingredient-parser`, which tells whether a line starts with a quantity.
- **Links into the app:** `MainActivity` passes a `CookingLink` from timer notifications to `KombuApp`, which handles it once signed in and clears it. A shared text can use the same path.
- **The template.** The household's prompt template (kept in the maintainer's private notes, not in the repository) fixes:
  - the order of the metadata fields;
  - a category from a fixed list;
  - 2 to 6 lowercase keywords;
  - times in the timer format;
  - grams, or millilitres for drinks, with spoon measures only in brackets.

  Each step contains its ingredient lines in full, such as `3 g Salz (½ TL)`. Cooking mode scales both measures there, the grams and the spoon in brackets, while the ingredient list keeps the bracket as a note. Nothing in the import depends on this.
- **The household's card:**
  - first line the title;
  - a description paragraph starting with the metadata line;
  - the headings `ZUTATEN`, `SCHRITTE` and `NOTIZEN` in capitals;
  - `• ` before each ingredient line;
  - `1. ` before each step;
  - `⏱ 10 Min.` at the end of some steps;
  - units in grams with spoon measures in brackets, such as `3 g Salz (½ TL)`.

## Goals / Non-Goals

**Goals:**

- A shared card fills every field the template carries, with ingredient lines exactly as written.
- Any other text yields a usable draft (R7), and the user always reviews before anything is stored.
- Parsing lives in a pure module and is covered by tests on invented cards.

**Non-Goals:**

- URL import (O12), files, images, several recipes per share.
- Keeping the notes (D21).
- Recognising categories against a fixed list. The template already writes one, and the editor offers the existing categories.

## Decisions

### D1 `RecipeImport.parse` in `recipe-import`

`RecipeImport.parse(text: String): ImportedRecipe` never throws. `ImportedRecipe` has:

- `values: RecipeValues`: name, description, category, keywords, servings, three times, ingredients and steps; no source URL;
- `notes: Set<ImportNote>`, one of `SERVINGS_MISSING`, `NOTES_LEFT_OUT` and `LITTLE_FOUND`.

`LITTLE_FOUND` is set when neither ingredients nor steps were found.

Line endings are normalised and the text is split into lines. A line is a section heading when, trimmed and without a trailing colon, it equals one of these words, in any case:

| Section | German | English |
|---|---|---|
| Ingredients | `Zutaten` | `Ingredients` |
| Steps | `Schritte`, `Zubereitung` | `Steps`, `Instructions`, `Directions`, `Method` |
| Notes | `Notizen`, `Tipps` | `Notes`, `Tips` |

A text with an ingredient or a step heading is a **card** (D2). Any other text goes to the **fallback** (D4).

### D2 Reading a card

- **Name:** the first non-blank line, without leading Markdown marks (`#`, `**`).
- **Description:** the lines between the name and the first heading, joined with line breaks and trimmed. If it starts with `[` and contains a closing `]`, the bracket is the metadata line (D3), and the description is the rest.
- **Ingredients:** each non-blank line of the ingredient section.
  - A leading bullet (`•`, `-`, `*`, `–`) and the spaces after it are removed.
  - A line without a bullet that ends with `:` stays as written; the ingredient parser classifies it as a heading.
- **Steps:** a line starting with `\d+[.)]\s+` starts a step. Other non-blank lines are appended to the current step with a space, or start the first step when none exists yet. Timer marks: `⏱\s*(.+)$` within a step becomes ` (duration)`, and a line made only of a timer mark is appended to the step before it. The duration text is kept as written, so `⏱ 2h, 30 Min.` becomes `(2h, 30 Min.)`; cooking mode reads it with `StepDurations`, which joins `2h, 30 Min.` into one duration.
- **Notes:** the notes section is skipped, and `NOTES_LEFT_OUT` is set when it had text.
- **Unknown headings** cannot occur. A line that is not a known heading belongs to the current section.

### D3 Metadata line

The bracket content is split at `·`, and each part at its first `:`. Keys are compared without case and trailing dots:

| Field | German keys | English keys | Value |
|---|---|---|---|
| Servings | `Portionen` | `Servings` | the first integer of at least 1, so `12 Pizzen` is 12 and the unit is dropped, as Cookbook stores a number; otherwise empty |
| Category | `Kategorie` | `Category` | trimmed |
| Keywords | `Stichwörter`, `Schlagwörter` | `Keywords`, `Tags` | split at `,`, trimmed, empty ones dropped, duplicates removed |
| Preparation time | `Vorbereitung` | `Prep`, `Preparation` | the first `StepDurations` finding |
| Cooking time | `Zubereitung`, `Kochzeit` | `Cook`, `Cooking` | as above |
| Total time | `Gesamt`, `Gesamtzeit` | `Total` | as above |

The template writes times in the timer format (`45 Sek.`, `30 Min.`, `1h, 30 Min.`), which `StepDurations` reads, joining `1h, 30 Min.` into one duration. A time is stored as `RecipeTime.Known`, so the editor shows hours and minutes. The editor and stored recipe times work in whole minutes, so a time is rounded to the nearest minute and is at least one minute: `45 Sek.` becomes 1 minute. An unreadable time stays empty instead of `Raw`: a new recipe should not carry text Cookbook cannot read. Unknown keys are ignored.

### D4 Fallback for other text

- **Name:** the first non-blank line, cleaned as in D2.
- **Lines:**
  - a line with a bullet, or one that `IngredientParser` reads as measured, is an ingredient line, without its bullet;
  - a numbered line is a step, and timer marks are handled as in D2;
  - the other lines before the first ingredient or step form the description;
  - other lines after that continue the step before them, or are dropped when no step exists yet.
- **Servings:** found anywhere in the text with `(?i)\b(?:für|for)\s+(\d+)\s+(?:Personen|Portionen|people|persons|servings)\b`, `\b(\d+)\s+(?:Portionen|Personen|servings)\b` or `\bserves\s+(\d+)\b`. The first match wins.

The fallback is deliberately small, because the household shares only cards (proposal). It satisfies R7 for the core fields; timers come along through the step text.

### D5 Share target and app link

- **Manifest:** `MainActivity` gets an intent filter for `android.intent.action.SEND` with `text/plain`. It stays the single activity and is already exported.
- **App link:** `CookingLink` becomes a sealed `AppLink` with `Cooking(localId, step)` and `Import(text)`. `MainActivity` reads `Intent.EXTRA_TEXT` for a send intent, in `onCreate` on a first start and in `onNewIntent`. A blank text is ignored. The text is cut at 20,000 characters to keep the back stack's saved state small; a recipe card is about 3,000.
- **Single instance:** `MainActivity` uses `launchMode="singleTask"`. With the standard mode, a task started by a share has that share as its root intent. Android compares intents without their extras, so it treats the next share as equal and only brings the task to the front, without calling `onNewIntent`, and the second recipe would be lost. The emulator test found this. With a single instance every share and timer link arrives through `onNewIntent`, and Kombu opens in its own task instead of the sharing app's.
- **Handling:** `KombuApp` handles links only while signed in, so a share received while signed out waits in `MainActivity` until the login completes (spec "Share target"). An import link pushes `Route.RecipeEditor(localId = null, sharedText = text)` on top of the current stack.

### D6 Editor with a draft

- `Route.RecipeEditor` gets `sharedText: String? = null`, and `RecipeEditorViewModel` takes it as a constructor parameter.
- On first open, without an `opened` key yet, a new recipe with a shared text is parsed with `RecipeImport.parse`:
  - the form becomes `EditorForm.of(imported.values)`;
  - the notes are stored under a new key `importNotes`, so they survive process death.
- `opened` stays the empty recipe, so saving creates a new recipe with every filled field, as for a typed-in one. The existing name check and the "unsaved changes" question apply unchanged.
- `EditorUiState` gets `importNotes: Set<ImportNote>`. The editor screen shows them in a card above the fields:
  - "Imported from shared text. Check the fields before saving.";
  - "No servings found.";
  - "The notes were not imported.";
  - "Little was recognised in the shared text."

### Offline behaviour and failure modes

The import is local: parsing, the editor and saving work without network. The recipe uploads with the next sync, like any new recipe.

| Failure | What happens |
|---|---|
| Empty or blank share | Ignored |
| Huge share | Cut at 20,000 characters |
| Text that is no recipe | The editor opens with the first line as name and the "little recognised" note, and the user discards it |
| Name already taken | The editor's existing check refuses it on save (spec "Recipe name") |
| Process death while reviewing | The form and notes are restored from `SavedStateHandle`, and the back stack keeps the shared text |

## Test strategy

**JVM, `recipe-import`** (JUnit 5): invented cards shaped like the household's, in German and English, with no private recipe text. They cover every scenario of the `recipe-import` spec:

- the full metadata line, hours, unreadable values, unknown keys and missing fields;
- bullets of every kind and headings in the ingredient list;
- steps with `1.` and `1)`, continued lines, and timer marks at the end and on their own line;
- headings in different cases and with a colon;
- notes left out;
- the fallback with a plain answer and each servings phrase;
- a single sentence;
- empty and random text, which never throws.

**JVM, `app`** (Robolectric):

- `AppLink` from send intents (text, blank, cut) and from timer intents;
- `KombuApp` opening the editor for an import link, while signed in and after a login;
- `RecipeEditorViewModel` with a shared text: the form, the notes, surviving a recreated handle, saving creating a recipe, discarding creating none;
- Compose tests of the import notes in English and German.

**Emulator:** share a card with `adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT …`, check the editor, save, and see the recipe uploaded to the local test Nextcloud with the timer brackets in its steps.

**Phone, by the user:** share one card from the assistant app.

The thresholds stay met: the new module is small and fully tested, and the `app` changes are covered above.

## Risks / Trade-offs

- **The assistant may change its output** (headings, bullets, the timer mark). The parser accepts the common variants. Ingredient lines and steps are kept as written, so a change shows up in the editor before anything is saved.
- **The fallback may put a heading or a sentence in the wrong field.** The user reviews every import, and the "little recognised" note marks the weakest case.
- **`Zubereitung` is ambiguous in German.** As a section heading it means the steps, and as a metadata key the cooking time. D1 and D3 read it in their own context: a heading line versus a key inside the bracket.

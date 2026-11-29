# Module recipe-import

Turns shared recipe text into a recipe draft for the editor (OpenSpec change `recipe-share-import`). Nothing is stored here; the app opens the draft in its editor for review.

`RecipeImport.parse` returns an `ImportedRecipe`: the `RecipeValues` of the draft and `ImportNote`s on what it could not take over (no servings, notes left out, little recognised).

The primary source is the structured recipe card of an AI assistant app:

- the name on the first line;
- a description that starts with a metadata line such as `[Portionen: 2 · Kategorie: Hauptgericht · Stichwörter: italienisch, hähnchen · Vorbereitung: 15 Min. · Zubereitung: 20 Min. · Gesamt: 1h, 5 Min.]`, also with the English keys `Servings`, `Category`, `Keywords`, `Prep`, `Cook`, `Total`;
- the sections `ZUTATEN`/`INGREDIENTS` (bulleted lines, kept as written without the bullet), `SCHRITTE`/`STEPS` (numbered steps; a timer mark `⏱ 10 Min.` becomes `(10 Min.)`) and `NOTIZEN`/`NOTES` (left out).

Other text is read on a best-effort basis: the first line as the name, bulleted or measured lines as ingredients, numbered lines as steps, and servings from phrases such as `für 4 Personen` or `serves 4`.

This module is pure Kotlin/JVM and has no Android dependency.

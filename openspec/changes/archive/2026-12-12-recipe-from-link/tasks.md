# Tasks

## 1. Reading recipe pages (`recipe-import`, pure Kotlin)

- [x] 1.1 Add `SharedLink.find(text): String?` with KDoc (design D2). Verify with JVM tests, one per scenario of spec recipe-import "Shared link":
  - a link alone; a title and a link; a recipe card with a link in its notes;
  - also: trailing punctuation, `http` and `https`, other schemes refused, three lines refused, two links refused.
- [x] 1.2 Add `RecipePage.read(html, pageUrl): ImportedRecipe?` and the new field `ImportedRecipe.imageUrl`, with KDoc (design D1). Verify with JVM tests on small synthetic HTML fixtures under `src/test/resources`, with no real recipe or site (R4). There is one test per scenario of "Recipe from schema.org data", "Fields from a recipe page" and "Image of an imported recipe":
  - a plain recipe, `@graph`, a type list, two recipes, a broken JSON block before a good one;
  - sections, `HowToStep` without text, instructions as plain text;
  - yields as text, number and list; ISO times; keywords as text and list;
  - entities and tags; image as text, list and `ImageObject`; no recipe returns `null`;
  - the notes `SERVINGS_MISSING` and `LITTLE_FOUND`.

  `RecipeImport.parse` keeps its tests green.
- [x] 1.3 Add `RecipePageClient` and `PageResult` with KDoc (design D3), with OkHttp as an implementation dependency and MockWebServer as a test dependency of `recipe-import`. Verify against MockWebServer:
  - an HTML page; a redirect; 404 → `HttpError`; `application/pdf` → `NotHtml`;
  - a 3 MB body with and without `Content-Length` → `TooLarge`; a stalled body → `Timeout`;
  - the charset from the header and from `<meta charset>`;
  - the request carries the generic user agent, no `Authorization` and no `Cookie` header;
  - an `http` link is requested as `https`.

  Run `./gradlew :recipe-import:check`: the coverage threshold, detekt and the warnings check stay green.

## 2. Cookbook import (`cookbook-client`)

- [x] 2.1 Add `CookbookClient.importRecipe(credentials, url)` and `ImportOutcome` with KDoc (design D5). Verify against MockWebServer:
  - the request is `POST index.php/apps/cookbook/api/v1/import` with the JSON body `{"url": …}`;
  - 200 with a recipe JSON → `Imported` with its `id`; 409 → `Exists`; 400 → `Refused` with the message; 401 → the existing sign-in failure;
  - an unreachable server → `Unreachable`.

  Note in the KDoc that the route and the codes were checked against Cookbook 0.10.3 and 0.11.12. `./gradlew :cookbook-client:check` stays green.

## 3. Link import screen and editor (`app`)

- [x] 3.1 Route links from the share target (design D2): `AppLink.ImportLink(url)`, `sharedText()` uses `SharedLink.find`, and `KombuApp` pushes `Route.LinkImport(url)`. A share while signed out starts the import after sign-in, as for text. Verify with Robolectric:
  - a shared link opens the link import, and a shared card still opens the editor (spec "Share target", scenario "Share a link");
  - `MainActivityTest`'s share tests stay green.
- [x] 3.2 Add `Route.LinkImport`, `LinkImportViewModel` and `LinkImportScreen` (design D4). Wire `RecipePageClient` from `AppContainer.httpClient.newBuilder()`, and `ConnectivityManager` for the offline state. Add the strings in `values/` and `values-de/`:
  - loading from the host, and cancel;
  - each failure: no recipe on the page, page could not be loaded, not a web page, too large, offline;
  - "Import with Cookbook", which says that Cookbook saves the recipe.

  Verify with Robolectric and a fake page client, one test per scenario of "Loading a recipe page" and "Page without a readable recipe": loading with cancel, too large, no recipe data with both buttons, offline without the Cookbook button.
- [x] 3.3 Let the editor open from a link draft (design D4):
  - `Route.RecipeEditor(linkDraft)`, with the draft's encoding cut to the saved-state limit;
  - the base `{"image", "url"}` for the new recipe;
  - the note "imported from <host>" (new string, en + de), next to the existing servings and little-found notes.

  Verify with Robolectric:
  - a page draft opens the editor with name, ingredients, steps and the host note ("Recipe page", "Note names the site", "No servings on the page");
  - saving stores a recipe whose JSON has `image` and `url` from the page ("Image object"), and none without an image ("No image");
  - cancelling stores nothing;
  - the editor's name check still refuses a taken name.
- [x] 3.4 Add the Cookbook fallback to the link import (design D5): `importRecipe`, then `syncNow` and the wait for the local recipe with that remote id, with a 60 s limit. Add the strings for "already exists", "could not import" and "stored, will appear after the next sync". Verify with Robolectric, a fake client and the test sync, one test per scenario of "Import through Cookbook":
  - imported → the recipe view opens;
  - 409 → the message, nothing changed;
  - 400 → the message, nothing stored;
  - the wait runs out → the "next sync" message.

## 4. Search field and link symbol (`app`)

- [x] 4.1 Offer the link import in the recipe search (design D6): `linkOffer` in `RecipeListViewModel`, and one suggestion row with the link icon and the strings "Get recipe from this link" and its content description (en + de). Verify with Robolectric, one test per scenario of spec recipe-browsing "Link in the search field": pasted link, starting the import (the field is emptied and `Route.LinkImport` is pushed), a link with more text. `RecipeSearchTest` stays green.
- [x] 4.2 Make the link symbol an action (design D7):
  - add `InputField.actions` and `FieldAction`, and remove `ComingFunction.RECIPE_LINK`;
  - the recipe field's link action reads the clipboard, then fills and focuses the field, or focuses it and shows the hint (new string, en + de).

  Verify with Robolectric, one test per scenario of spec input-bar "Link symbol" (link in the clipboard, no link in the clipboard). `BottomInputBarTest`, `RecipeSearchTest.symbolsOfComingFunctions` and `InputBarLookTest` stay green, adapted where they name the link as coming: the camera and the microphone still show "coming soon", the link does not.
- [x] 4.3 Run `./gradlew build`: tests, coverage thresholds, detekt with formatting, Android Lint and warnings as errors, all green, with no new baseline and no suppression without a justifying comment. CI is green on `dev`.

## 5. Device

- [x] 5.1 Device check on the Pixel with a build of this change, only with the maintainer's OK; restore the screen timeout afterwards:
  - share a public recipe page from the browser, check the editor's fields and the host note, and cancel unless the maintainer wants to keep the recipe;
  - paste a link into the search, and try the link symbol with and without a link in the clipboard;
  - try a page without recipe data and see the fallback offer, without importing unless the maintainer wants it.

  Note the results without naming sites the household uses (R4). Fix or file anything found.

  - Done on 2026-12-12 on the Pixel 8 (Android 17, `v0.2.0-dev.22`) with a public recipe page the household does not use, shared from Chrome: the editor showed the host note and filled name, description, category, keywords, servings, the three times, six ingredients and five steps; "Discard" saved nothing. The same link typed into the search offered "Get the recipe from this link" and opened the same editor. The link symbol with plain text on the clipboard showed the hint to paste a recipe link and opened the keyboard; with a link on the clipboard it put the link into the search. A page without recipe data showed "Kombu found no recipe on this page" with the offer to import with Cookbook, which was cancelled. Nothing found to fix. The screen timeout was unchanged (60 s).

## Workflow follow-up

- Code review at level high, then a dev release by the rules in AGENTS.md.
- Archive with `/openspec-archive-change recipe-from-link`, then update the status doc "Kombu – Projektstatus".

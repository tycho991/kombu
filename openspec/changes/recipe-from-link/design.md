# Design

## Context

- **Shared text today:** `AppLink.Import(text)` pushes `Route.RecipeEditor(sharedText = …)`. The editor view model runs `RecipeImport.parse` when it opens. It keeps the draft in its `SavedStateHandle`, and for a new recipe it saves `RecipeFields.write(EMPTY, fields, values)`. `RecipeValues` has no image field, so the editor cannot carry an image.
- **Modules:** `recipe-import` is pure Kotlin and depends on `cookbook-client` (for `RecipeValues`), `duration-parser` and `ingredient-parser`. `duration-parser` has `IsoDuration.parse`. `cookbook-client` uses OkHttp and kotlinx.serialization and tests against MockWebServer.
- **The app's HTTP client:** `AppContainer.httpClient` sends Kombu's user agent and logs nothing. It is meant for Nextcloud; a page download needs other limits.
- **Cookbook import:** the route `POST index.php/apps/cookbook/api/v1/import` with the parameter `url` (JSON or form) behaves the same in 0.10.3 and 0.11.12. It answers 200 with the stored recipe's JSON, which includes its `id`. It answers 409 when a recipe of that name exists: Cookbook's message is "Another recipe with that name already exists", without the name. Every other failure is 400 with a message, including invalid URLs, which 0.11.12 checks for `http`/`https`. The import downloads and stores the recipe and its image right away.
- **Images:** when Cookbook stores a new recipe whose `image` is an `http(s)` address, it downloads the image itself, in both versions. Kombu's recipe sync then fetches it like any other recipe image.
- **The bottom bar:** `BottomInputBar` (unified-input-bar) shows `coming` symbols while the field is empty. `RecipeListScreen.SearchBar` passes `[RECIPE_LINK, RECIPE_PHOTO, VOICE]`, and every symbol leads to the "coming soon" notice.

## Goals / Non-Goals

**Goals:**
- One reader for JSON-LD recipes in `recipe-import`, tested on the JVM with synthetic pages.
- The link draft goes through the existing editor, with its name check and import notes, and carries an image address and a source link to the save.
- A small, bounded page download that sends nothing personal.
- The Cookbook fallback never overwrites anything and reuses the recipe sync to bring the recipe in.

**Non-Goals:**
- No microdata or RDFa, no headless browser, no cookie handling.
- No image preview in the editor.
- No offline queue for links: a link needs the network at the moment it is used.

## Decisions

### D1 JSON-LD reader in `recipe-import`, without an HTML library
A `RecipePage.read(html, pageUrl): ImportedRecipe?` function finds every `<script type="application/ld+json">` block. It matches the tag case-insensitively and accepts any attribute order and quote style. It parses each block with kotlinx.serialization's `Json` (lenient) and walks objects, lists and `@graph` to find the first object whose `@type` is `Recipe` or a list containing it. A block that does not parse is skipped. The function maps the recipe to `RecipeValues`:
- **Text fields:** `name`, `description`, `recipeCategory` (first entry), and `keywords` (a comma text or a list). Tags are stripped and entities decoded: named entities for the common set (`amp`, `lt`, `gt`, `quot`, `apos`, `nbsp`, umlauts and `szlig`), plus numeric ones.
- **Ingredients:** `recipeIngredient`, or the older `ingredients`, each line as text.
- **Steps:** `recipeInstructions` as text (split at line breaks), `HowToStep.text` (or its `name` when there is no text) and `HowToSection.itemListElement`. A section's name is prefixed to its first step as `Name: step`.
- **Servings:** `recipeYield`, the first number found in a text, a number or a list.
- **Times:** `prepTime`, `cookTime` and `totalTime` through `IsoDuration.parse`, in whole minutes, as `RecipeTime` does today.
- **Source link:** `pageUrl`.
- **Image:** `image` as text, a list, or an `ImageObject` with `url`/`contentUrl`. The first `http(s)` address is returned in `ImportedRecipe.imageUrl`, a new nullable field.
- **Notes:** the existing `SERVINGS_MISSING` and `LITTLE_FOUND`.

The function returns `null` when no recipe object exists. *Alternatives:* jsoup (MIT) would also give microdata, but it is a 400 kB dependency for one tag type, and microdata is out of scope. A full HTML tokenizer is overkill, because script contents are raw text up to `</script>`.

### D2 Shared-link recognition in `recipe-import`
`SharedLink.find(text): String?` applies the rule of the spec "Shared link": either a single token, or at most two non-blank lines with exactly one `http(s)` URL, whose other line has no URL. It returns the URL with trailing punctuation removed. The same function serves the share target, the search field and the clipboard, so all three agree. `AppLink.sharedText()` returns `AppLink.ImportLink(url)` when it matches, and `AppLink.Import(text)` otherwise.

### D3 Page download: its own bounded OkHttp client in a pure module
`RecipePageClient` lives in `recipe-import`, which gains OkHttp as an implementation dependency (already used by `cookbook-client`). It is built from the app's client with `newBuilder()`, so it shares the connection pool and dispatcher, but changes the settings:
- **Requests:** no authenticator, no cookie jar (OkHttp's default is none), and no Nextcloud interceptor. A generic user agent `Kombu/<version> (recipe import)`. `Accept: text/html,application/xhtml+xml`.
- **Timeouts:** connect 10 s, a whole-call timeout of 20 s.
- **Redirects:** followed, at most OkHttp's default.
- **Scheme:** `http` is rewritten to `https` before the call, and cleartext is never used (the network security config already forbids it).
- **Response checks:** a non-2xx status → `PageResult.HttpError(code)`; a content type that is not HTML → `NotHtml`; more than 2 MB, counted on the stream (not only `Content-Length`) → `TooLarge`.
- **Encoding:** the body is decoded with the charset from the header, then from `<meta charset>`, then UTF-8.
- **Other failures:** `UnknownHostException`/`ConnectException` → `Unreachable`, a timeout → `Timeout`.

*Alternative:* using the app's client unchanged would send Kombu's Nextcloud user agent with no size limit.

### D4 Link-import screen and route
`Route.LinkImport(url)` shows a small screen with the page's host, a progress indicator and "Cancel". Its `LinkImportViewModel` runs the following:
1. **Download and read:** `RecipePageClient.load(url)`, then `RecipePage.read`.
2. **Success:** the screen replaces itself on the back stack with `Route.RecipeEditor(linkDraft = …)`. The draft travels as a compact JSON string: the `RecipeValues` encoded as the editor already encodes its form, plus `imageUrl`, `sourceHost` and the notes. It is cut by the existing `MAX_SHARED_LENGTH` rule for the back stack's saved state; a draft over the limit drops its description first, then its last steps, then its last ingredient lines, with `LITTLE_FOUND` semantics untouched. A single field that is oversized on its own, such as a huge image address or raw time text, is dropped or cut first, so that it does not cost the recipe its steps. A shortened draft carries the note `SHORTENED`, which the editor shows, so the user is not left with a silently incomplete recipe. Each round drops about as many characters as are over the limit, so a very long recipe is not re-encoded once per line.
3. **Failure:** the screen shows the reason (`no recipe on the page`, `the page could not be loaded`, `not a web page`, `too large`, `offline`) and the buttons "Import with Cookbook" and "Cancel".
4. **Offline:** detected with `ConnectivityManager` (an active network with `NET_CAPABILITY_INTERNET`). It hides the Cookbook button.

The editor gains the parameter `linkDraft`. With it, it opens like an import, with notes. Its saved base for a new recipe is `{"image": imageUrl, "url": sourceUrl}` instead of `EMPTY`, so `RecipeFields.write` keeps the image address. The import note says "imported from <host>" (new string with a placeholder). *Alternative:* doing the download inside the editor would mix network states into a screen that is about the form, and would leave the editor open on a failure that has nothing to edit.

### D5 Cookbook fallback through the sync
`CookbookClient.importRecipe(credentials, url): NextcloudResult<ImportOutcome>` has three outcomes:
- `Imported(remoteId)`, for 200;
- `Exists`, for 409;
- `Refused(message)`, for 400.

The other statuses map as the client's existing `status()` does: 401 is sign in again, 5xx and offline are a failure. After `Imported`, the view model calls `SyncControl.syncAfterServerChange()`: like `syncNow()` it needs no network constraint, but it is unique work of its own name instead of the manual one, so that it is not dropped while a manual sync runs, which may have listed the server's recipes before the import; nor is it appended to that sync, whose failure or backoff would hold it back. `SyncRunner`'s lock still runs the syncs one at a time. While it waits, the view model asks for a sync once more the first time no sync runs and the recipe has not arrived, also when the blocking sync ended before the wait began, so a request dropped for a sync that had already listed the server's recipes, such as the one of an earlier Cookbook import, is made up for. Only once, so that failing syncs, for example with revoked credentials, are not repeated for the whole wait. A link shared again closes its earlier import as a cancel would and starts afresh; a recipe Cookbook has already stored then arrives with the next sync. It then waits up to 60 s for a local recipe with that `remoteId`, by observing the existing remote-id query, and replaces itself with `Route.RecipeDetail(localId)`. If the wait times out, it says that Cookbook has stored the recipe and that it will appear after the next sync, and it closes. `Exists` and `Refused` show their messages, store nothing and leave the screen open with "Cancel". *Alternative:* inserting the returned JSON locally as synced would save the wait, but it would create a second write path next to the sync and would miss the image and `dateModified` that the sync brings.

### D6 Search field offer
`RecipeListViewModel` derives `linkOffer: String?` from the search text with `SharedLink.find`, restricted to a single token, so the offer shows only for a link alone. While it is set, `SearchBar` passes `BottomInputBar` one suggestion row, "Get recipe from this link", with the link icon and a content description, instead of the recipe suggestions. Tapping it clears the search and calls `onImportLink(url)`, which pushes `Route.LinkImport(url)`. The recipe list keeps filtering as it does today: a URL matches nothing.

### D7 The link symbol as an action
`InputField` gains `actions: List<FieldAction>`, symbols that work, shown before the `coming` ones while the field is empty. `ComingFunction.RECIPE_LINK` is removed. The recipe field gets the action `Link` (icon `ic_link`, label `input_recipe_link`), whose handler does the following:
- **Reading the clipboard:** `ClipboardManager.primaryClip`, read only on this tap. Android 12+ shows its own "pasted" toast.
- **A link in the clipboard:** when `SharedLink.find` returns a single-token link, the handler sets the search text and requests focus.
- **No link:** it requests focus and shows the snackbar "Paste a recipe link to get the recipe" (new string).

The camera and the microphone stay `coming`. *Alternative:* a separate URL dialog was offered and not chosen by the maintainer.

## Risks / Trade-offs

- **[Sites without JSON-LD, or with recipes rendered by JavaScript]** → the Cookbook fallback covers some of them; it uses the same kind of data on the server, so it helps mainly with pages that block the phone's request or are too large. The failure screen is honest about which case occurred.
- **[Sites blocking unknown user agents]** → the generic user agent may be refused (403). This is shown as "the page could not be loaded", and Cookbook is offered.
- **[Large pages with inline data]** → 2 MB covers typical recipe pages, whose HTML is usually 100–800 kB. The limit is counted on the stream, so memory stays bounded.
- **[Draft in the back stack's saved state]** → the draft is cut as described in D4; ingredients and the name are kept first.
- **[Image download by the server]** → when Cookbook cannot fetch the image, the recipe is still stored without one; Kombu does not retry.
- **[Cookbook stores right away]** → this is the user's explicit choice, after Kombu's own reading failed; the button says that Cookbook imports and saves the recipe.
- **[Privacy]** → only the page's host sees the request, with the generic user agent. No account data goes to it. The Cookbook fallback sends the link to the user's own server.

## Test strategy

- **JVM (`recipe-import`):**
  - `RecipePage` with synthetic HTML fixtures: plain, `@graph`, list type, sections, entity-encoded text, yields in several forms, ISO times, image forms, two recipes, broken JSON blocks, no recipe;
  - `SharedLink` for the spec's cases;
  - `RecipePageClient` against MockWebServer: HTML, redirect, 404, a non-HTML type, an oversized body without and with `Content-Length`, a timeout, a charset from the header and from meta.
- **JVM (`cookbook-client`):** `importRecipe` against MockWebServer for 200, 409, 400 and 401, with the request's path and body.
- **Robolectric (`app`):**
  - the share routing of a link versus a card;
  - the link-import screen: loading, success opening the editor with fields and the host note, every failure text, the offline state without the Cookbook button, the Cookbook path with a fake client and the sync completing (opens the recipe), 409, and the wait timeout;
  - the editor saving a link draft with `image` and `url` in the stored JSON;
  - the search offer and its tap;
  - the link symbol with and without a clipboard link, and that the camera and the microphone still show the coming notice.
- **Device (Pixel, with the maintainer's OK):** sharing a real recipe page from the browser; the fallback on a page without JSON-LD, without saving a recipe unless the maintainer wants it; the clipboard toast.
- **Coverage:** the new code in `recipe-import` and `cookbook-client` is fully exercised by its JVM tests, and the app's screens by Robolectric. The modules keep their thresholds without exceptions.

## Migration Plan

No data migration. The editor's saved state gains an optional field, and old saved states without it open as before. Rollback means reverting the commits; recipes imported in the meantime are ordinary Cookbook recipes.

# Proposal

## Why

Many recipes the household wants to keep are on web pages. Today the only way to get one into the Cookbook through Kombu is to retype it or to share an assistant's recipe card. The recipe bar already shows a link symbol that only says "coming soon" (unified-input-bar). Most recipe sites describe their recipe in schema.org data, so Kombu can read it and fill the editor. Cookbook also has a server-side import that Kombu can fall back on.

## What Changes

- **Reading a recipe from a link:** Kombu downloads the page and reads its schema.org `Recipe` from the JSON-LD blocks: name, description, ingredients, steps, servings, the three times, category, keywords, image and source link. It then opens the editor for a new recipe with these fields filled in and an import note. As with a shared card, nothing is stored until the user saves. When the recipe is saved, the page's image becomes the recipe's image; Cookbook downloads it.
- **Fallback through Cookbook:** when Kombu cannot read a recipe from the page (no schema.org recipe, the page cannot be loaded, it is too large or not HTML), it says so. It then offers to let Cookbook import the link on the server. That import stores the recipe right away. Kombu then syncs and opens the new recipe. If Cookbook already has a recipe of that name, Kombu says so and changes nothing.
- **Entry points:**
  - **Sharing a link from the browser:** a shared text that is only a link, or a page title and a link as browsers send them, starts the link import instead of the card import.
  - **Pasting a link into the recipe search:** a link in the search field offers "Get recipe from this link" directly above the field.
  - **The link symbol in the recipe bar:** it puts a link from the clipboard into the search field, so that the offer appears. Without a link in the clipboard, it focuses the field and shows a short hint to paste one. The link symbol is no longer a coming function; the camera and the microphone stay coming functions.
- **Out of scope:**
  - schema.org microdata and RDFa: only JSON-LD is read;
  - pages that need a login, JavaScript or cookies to show their recipe;
  - choosing between several recipes on one page: the first is taken;
  - importing many links at once;
  - a recipe from a photo, and voice input;
  - re-importing a link into an existing recipe.

## Capabilities

### New Capabilities

None. Link import belongs to `recipe-import`, which already owns getting recipes from outside into the editor.

### Modified Capabilities

- `recipe-import`:
  - "Share target" changes: a shared link starts the link import.
  - New requirements: reading a recipe page, fields from schema.org, the image of an imported recipe, the fallback through Cookbook, and the editor's import note for a link.
- `recipe-browsing`: new requirement "Link in the search field", for the offer above the search field.
- `input-bar`: new requirement "Link symbol" for what the link symbol does. "Symbols of coming functions" stays as it is: the notice that a function is coming applies only while that function does not exist, so the camera and the microphone keep it and the link symbol loses it.

## Impact

- **`recipe-import` (pure Kotlin):**
  - a schema.org reader that finds JSON-LD blocks in HTML and maps a `Recipe` to the editor's fields, with kotlinx.serialization (already used) and `duration-parser`;
  - recognition of a shared link;
  - synthetic, anonymised HTML fixtures (R4).
- **Page download:** a small OkHttp client with size, time and type limits, tested with MockWebServer as in `cookbook-client`. It sends only the page's address and a generic Kombu user agent: no account data, no cookies. It allows HTTPS only; an `http` link is tried as `https`.
- **`cookbook-client`:** `importRecipe(url)` for `POST index.php/apps/cookbook/api/v1/import`. It is the same in Cookbook 0.10.3 and 0.11.12: 200 with the stored recipe, 409 for an existing name, 400 for other failures.
- **`app`:**
  - a link-import screen for loading, failure and the fallback;
  - `AppLink.ImportLink` and the share routing;
  - the editor opening from a link draft, which keeps the image and source link for saving;
  - the search field offer, and the link symbol as a working action in `BottomInputBar`;
  - strings in `values/` and `values-de/` (R5).
- **Dependencies:** none new. jsoup (MIT) was considered for parsing HTML and left out: only `<script type="application/ld+json">` blocks are needed. No Google Play Services.
- **Rules relied on:**
  - R2: the fallback never overwrites; Cookbook refuses an existing name, and the editor keeps its name check.
  - R4: no personal recipes or pages in fixtures.
  - R5: no text in code.
  - R6: no site's text or graphics copied.
  - R7: the import degrades gracefully. What schema.org gives fills the fields, anything missing is left to the editor's notes, and a page without recipe data leads to the fallback.
- **Quality gates:** unchanged. The parser and the client keep the module coverage thresholds.

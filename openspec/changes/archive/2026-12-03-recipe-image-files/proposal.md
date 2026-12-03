# Proposal

## Why

Kombu is offline-first (D8): every recipe must be readable with its image without network. On the household phone, 24 of 67 recipes show no image in Kombu, although the Nextcloud web interface may show one. The cause is design D8 of `recipe-sync`: Kombu requests an image only when the recipe's `image` field is set. A test against a local Nextcloud 31 with Cookbook 0.11.12, the household's version, showed that Cookbook serves an image stored as `full.jpg` in the recipe folder even when the field is empty. Kombu never asks for such images.

The test also showed:

- Cookbook generates and serves `thumb` and `thumb16` from that file.
- It answers `406` to a recipe without any image file when only JPEG is accepted.
- Placing the file did not change the recipe's `dateModified`.

## What Changes

- **`sync`:** whether a recipe has an image is decided by the server's answer, not by the `image` field.
  - Every recipe the sync downloads or changes is marked for an image request.
  - `406`, or a body that is not an image, means "no image", as before.
  - When the full-size request says "no image", the thumbnail is not requested, so a recipe without image costs one request.
- **`data`:** a Room migration from version 1 to 2 marks every synced recipe stored without an image for one new request.
  - Recipes synced before this change get their image files at the next sync.
  - The schema itself does not change.
  - The local resolution "take the server's version" (`LocalEdits`) follows the same rule.
- **Tests:**
  - The sync tests cover:
    - an image file without an `image` field;
    - a recipe without any image costing one request;
    - the migration.
  - The fake Cookbook server already serves image files independent of the field.

Out of scope:

- Noticing an image file that is added later without any change to the recipe. Cookbook does not change `dateModified` for it, and checking every recipe on every sync would cost one request per recipe and run. Such an image arrives with the next change of the recipe.
- Uploading images (out of scope since `recipe-sync`).
- Changes to how images are shown (`recipe-browsing`).

The change relies on R2: no recipe or local edit changes; only image files are added. Of the fixed decisions it relies on D8, offline-first with images. No new dependencies.

## Capabilities

### New Capabilities

(none)

### Modified Capabilities

- `recipe-sync`: the requirement "Recipe images" decides by the server's image answer instead of the `image` field, and recipes already stored without an image are checked once.

## Impact

- `sync`: `PullStep.imageStateOf`, `PushStep` after an upload, `ImageStep`, which skips the thumbnail when there is no full-size image.
- `data`:
  - `LocalEdits.withImageRefresh`;
  - `KombuDatabase` version 2 with a migration and the exported schema `2.json`;
  - a migration test.
- Network: at most one extra request per recipe without an image, and only when the recipe is new or changed, plus one request per such recipe after the update.
- No quality gate is loosened.

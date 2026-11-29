# Design

## Context

The image handling comes from design D8 of `recipe-sync`. A row's `imageState` is one of three values:

- `MISSING`: request the image at the end of the next sync;
- `PRESENT`: both files are stored;
- `NONE`: no image.

`imageStateOf(server)` in `PullStep` sets `MISSING` only when the recipe's `image` field is set; otherwise it sets `NONE`. Three other places decide the image state:

- `PushStep.rebased` after an upload: it keeps `PRESENT` when the field is unchanged, else uses `imageStateOf`;
- `LocalEdits.withImageRefresh` when the user takes the server's version of a conflict;
- `ImageStep`, which requests full size and thumbnail for every `MISSING` row. When either answer is "no image", it stores `NONE`.

Facts from a local Nextcloud 31 with Cookbook 0.11.12, the household's version:

- With an empty `image` field and a `full.jpg` in the recipe folder, `GET …/image?size=full|thumb|thumb16` with `Accept: image/jpeg` answers `200` with JPEG.
- A recipe without any file answers `406`.
- Copying the file into the folder did not change `dateModified`.

On the household phone, 24 of 67 rows are `NONE` with an empty field. Two more are `NONE` although the field is set: there the server answered "no image".

The database is at version 1, with its schema exported to `data/schemas`. A `MigrationTestHelper` test already checks the exported schema.

## Goals / Non-Goals

**Goals:**

- Kombu stores every image the server serves for a recipe, whatever the `image` field says.
- Rows synced before this change get their images without user action.
- A recipe without an image costs one request, and only when it is new or changed.

**Non-Goals:**

- Finding image files added without any change to the recipe (proposal, out of scope).
- Changing how images are stored or shown.

## Decisions

### D1 The server's answer decides

`imageStateOf(server)` becomes "`MISSING` for every recipe that has a remote id". `ImageStep` then asks the server, and its answer sets `PRESENT` or `NONE` as before:

- `406`, or a body that is not an image, means "no image";
- a failure leaves `MISSING`.

`LocalEdits.withImageRefresh` uses the same rule.

Alternative considered: also request when `imageUrl` is present. Rejected: Cookbook adds `imageUrl` to every recipe it returns, so it says nothing.

### D2 One request when there is no image

`ImageStep` requests the full size first. When that answer is "no image", it stores `NONE` without requesting the thumbnail. When the full size is an image, it requests the thumbnail.

A thumbnail that is "no image" after a full-size image counts as no image, as before. That keeps "both files or none", because the list reads the thumbnail and the view reads the full size.

### D3 An upload keeps the image state when the `image` field is unchanged

After an upload, `rebased` keeps the row's current `imageState`, `PRESENT` or `NONE`, when the `image` field of the server's answer equals the field of the old base. Kombu does not upload images and its editor does not touch the field, so the image files on the server did not change through the upload. Otherwise it marks the row `MISSING`.

This avoids a `406` request after every edit of a recipe without an image.

### D4 Migration 1 → 2 rechecks rows without an image

`KombuDatabase` goes to version 2. The schema is unchanged, and `2.json` is exported. A `Migration(1, 2)` runs:

```sql
UPDATE recipes SET imageState = 'MISSING'
WHERE imageState = 'NONE' AND remoteId IS NOT NULL AND state != 'DELETED'
```

Locally created rows have no remote id and nothing to ask for. Rows deleted here would only download images that are about to go.

The migration is registered in `KombuDatabase.open`. The class keeps no destructive fallback, because the database holds unsent changes (R2).

Alternative considered: a one-time flag in DataStore that the sync reads. Rejected: it spreads one fact over two stores, and Room migrations are tested with the helper that is already there.

### Offline behaviour and failure modes

- The migration only marks rows and needs no network.
- Offline, rows stay `MISSING`, and the recipes show the placeholder as before.
- A failed or interrupted image request leaves `MISSING`, and the next sync tries again. Lost network and rejected credentials still stop the run (D8 of `recipe-sync`).
- A server that answers `500` for one image does not stop the others.
- After the update, the first sync makes at most one request per affected recipe, 26 on the household phone, plus a thumbnail for each recipe that has an image.

## Test strategy

- **JVM, `sync`** (JUnit 4 with `FakeCookbookServer`, which serves image files independent of the field):
  - a recipe with an empty field and an image file is stored with both sizes;
  - a recipe without any image makes exactly one image request and becomes `NONE`;
  - a changed recipe is requested again;
  - an upload of an unchanged-field recipe keeps `PRESENT` and `NONE` without an image request;
  - a failed full-size request leaves `MISSING`.

  The existing test that expects no request for an empty field is rewritten to the new rule.
- **JVM, `data`** (Robolectric):
  - `MigrationTestHelper` migrates a version-1 database with rows in every relevant state (synced `NONE`, `PRESENT`, created, deleted, conflict) and checks which rows become `MISSING`;
  - the exported-schema test covers version 2;
  - a `LocalEdits` test checks "take the server's version" for a recipe with an empty field.
- **Emulator**, optional: install over the build from before, against the local test Nextcloud. Its "Bildtest" recipe, a file without a field, gets its image after one sync.
- **Phone**: the 24 recipes are checked when the user installs the build.

The changed code is small and fully covered by these tests, so the coverage thresholds (`sync`/`data` 80 % lines) stay met.

## Risks / Trade-offs

- **More requests on the first sync after the update:** one per recipe without an image (~26). They run once.
- **An image added later as a file only is not noticed** until the recipe changes. This is accepted (proposal), and the web interface's own upload changes the recipe.
- **A server that serves a placeholder image for every recipe** would make every recipe show it. Cookbook 0.11.12 does not: it answers `406` when only JPEG is accepted. The client already rejects SVG and HTML bodies.

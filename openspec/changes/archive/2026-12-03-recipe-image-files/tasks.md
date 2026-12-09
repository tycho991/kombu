# Tasks

## 1. Sync decides by the server's answer (`sync`)

- [x] 1.1 Make `imageStateOf` mark every recipe with a remote id `MISSING` (design D1), and make `ImageStep` skip the thumbnail when the full size is "no image" (design D2). Rewrite `PullTest.recipeWithoutImageGetsNoPlaceholder` to the new rule. Verify with `PullTest` cases for:
  - an empty `image` field with an image file on the fake server: both sizes stored, `PRESENT`;
  - a recipe without any image: exactly one image request, `NONE`;
  - a changed recipe requested again;
  - a failed full-size request leaving `MISSING`.
- [x] 1.2 Make `PushStep.rebased` keep `PRESENT` or `NONE` when the server's `image` field equals the old base's field, and mark the row `MISSING` otherwise (design D3). Verify with `PushTest` cases: an edit of a recipe without image and an edit of a recipe with image make no image request and keep their state; a changed `image` field on the server's answer leads to a new image download.

## 2. Stored recipes and local resolution (`data`)

- [x] 2.1 Raise `KombuDatabase` to version 2. Export `data/schemas/…/2.json`, and register `Migration(1, 2)` in `KombuDatabase.open` with the update from design D4. Update the class KDoc. Verify with a `MigrationTestHelper` test that migrates a version-1 database and checks the rows:
  - synced `NONE` becomes `MISSING`, also in conflict;
  - `PRESENT`, created (no remote id) and deleted here stay unchanged.

  Also verify that the exported-schema test covers version 2.
- [x] 2.2 Make `LocalEdits.withImageRefresh` mark the row `MISSING` whenever the new base has a remote id (design D1). Verify with a test in `RecipeRepositoryTest` or `RecipeEditTest`: taking the server's version of a conflict whose `image` field is empty marks the image for a request.

## 3. Verification and docs

- [x] 3.1 Run `./gradlew check` and `openspec validate recipe-image-files --strict`. Update `README.md` if it says that recipes without an `image` field have no image. Push and confirm that CI is green.
- [x] 3.2 Emulator check (design Test strategy):
  - install the current `main` build;
  - sync with the local test Nextcloud;
  - install this change's build over it.

  Confirm that the "Bildtest" recipe (image file, empty field) shows its image after one sync, and that a recipe without any image stays without one. Record the result without server details.

  Result (2026-11-29, Android 16 emulator, local Nextcloud 31 with Cookbook 0.11.12): the update migrated the database from version 1 to 2; the next sync stored "Bildtest" in both sizes, and the three recipes without image cost one `406` request each and kept the placeholder.
- [x] 3.3 Phone check by the user: after installing, the recipes that showed no image get theirs where the web interface shows one.

  Partial result (2026-11-29, Pixel 8, debug build `45092d7`): the update migrated the database to version 2, and the next sync succeeded with no recipe left marked missing; the 26 recipes without image stayed without one, so the server answered "no image" for each. Final result (2026-12-03, Pixel 8, release build `0.2.0-dev.5`): 27 of 68 recipes show the placeholder, and the user confirmed in the web interface that each of them has no image there either.

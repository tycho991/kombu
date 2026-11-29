# Tasks

## 1. Robolectric runtime jars from Gradle

- [x] 1.1 Add `robolectric-android-all-36` and `robolectric-android-all-37` to the version catalog, and extend `configureAndroidUnitTests()` with the `robolectricRuntime` configuration, the `prepareRobolectricRuntime` sync task and the offline system properties of design D1. Verify that `./gradlew check` passes, and that it also passes locally with `~/.m2/repository/org/robolectric` moved aside. Document the update procedure in `CONTRIBUTING.md`.

## 2. View-model tests clean up

- [x] 2.1 Add `MainDispatcherRule` to `app/src/test` (design D2) with a test of its own: a tracked view model's scope is cancelled when the test finishes, and `Dispatchers.Main` is reset afterwards.
- [x] 2.2 Use the rule in the ten view-model test classes instead of their own `setMain` and `resetMain`, and track every view model they create. Verify that all `app` tests pass.

## 3. Verification

- [ ] 3.1 Push and confirm two consecutive green CI runs on `main`. Verify that `openspec validate ci-stability --strict` passes.

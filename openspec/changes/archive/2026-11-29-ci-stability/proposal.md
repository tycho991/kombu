# Proposal

## Why

Four CI runs failed in the last days without a fault in the code, and each passed when run again. That costs time and hides real failures.

- **Three runs:** Robolectric could not download its Android runtime jar from Maven at test time. Robolectric fetches it itself, outside Gradle's dependency resolution and cache, and every test class of a module failed with `MavenArtifactFetcher`.
- **One run:** `RecipeDetailViewModelTest` failed in `Dispatchers.setMain`, because `Dispatchers.Main` was used concurrently with setting it. View models created by earlier tests are never cleared. Their database flows keep running on background threads and resume on `Dispatchers.Main` while the next test replaces it.

## What Changes

- **Build:** The Android modules resolve Robolectric's runtime jars, the instrumented `android-all` jars for the SDK levels the tests use, as ordinary pinned dependencies from the version catalog. A task copies them into a build directory, and the unit test tasks run Robolectric in offline mode against that directory.
  - Gradle downloads the jars with its own retries and keeps them in its cache, which CI already restores.
  - A missing jar fails the build before any test runs, with a clear message, instead of failing every test class.
- **Tests:** a JUnit rule, `MainDispatcherRule`, sets `Dispatchers.Main` to a test dispatcher before each test. After the test it cancels the scopes of the view models the test created, and only then resets `Dispatchers.Main`. Every view-model test uses it instead of its own `setMain` and `resetMain`.
- `CONTRIBUTING.md` explains how to update the runtime jars together with Robolectric.

Out of scope: Other sources of flaky tests. They are handled when they show up.

No new dependency of the app: the `android-all` jars were already used by Robolectric at test time, and they are Apache-2.0. No quality gate is loosened. The tests run as before, only their runtime jars come from Gradle.

## Capabilities

### New Capabilities

(none)

### Modified Capabilities

- `continuous-integration`: a new requirement that tests resolve everything through the build and download nothing while they run.
- `code-quality`: a new requirement that tests stop the work they started, so that one test cannot break the next.

## Impact

- `build-logic`: the shared Android unit test configuration (`AndroidUnitTestConfiguration.kt`) and the version catalog.
- `app` tests: a new rule in the test sources, used by the ten view-model test classes.
- `CONTRIBUTING.md`.

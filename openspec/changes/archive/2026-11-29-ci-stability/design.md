# Design

## Context

**Robolectric runtime jars.** The modules `app`, `data` and `sync` run Robolectric tests, configured in `build-logic` through `configureAndroidUnitTests()`. Robolectric 4.17 downloads the instrumented `android-all` jar for each SDK level it runs on with its own `MavenArtifactFetcher` into `~/.m2`. Gradle's cache, which `setup-gradle` restores in CI, does not cover that directory. The tests use two levels:

| SDK level | Use | Jar |
|---|---|---|
| 37 | the target SDK, the default | `org.robolectric:android-all-instrumented:17-robolectric-15733970-i7` |
| 36 | tests with `@Config(sdk = [36])` | `org.robolectric:android-all-instrumented:16-robolectric-13921718-i7` |

**Dispatchers.** Ten test classes in `app` call `Dispatchers.setMain(UnconfinedTestDispatcher())` in `@Before` and `resetMain()` in `@After`, and never clear the view models they create. `stateIn(viewModelScope, WhileSubscribed)` and `flowOn(Dispatchers.IO)` keep their Room flows alive. When such a flow emits on an IO thread after the test, its continuation is dispatched through `Dispatchers.Main`. `TestMainDispatcher` detects this read racing with the next test's `setMain` and throws "`Dispatchers.Main` is used concurrently with setting it".

## Goals / Non-Goals

**Goals:**

- No network access by Robolectric during tests.
- No test failing because of work left over from an earlier one.

**Non-Goals:**

- Retrying failed tests. That would hide real failures.
- Changing the Compose tests: they run their own view models inside the composition, which `createComposeRule` disposes.

## Decisions

### D1 Runtime jars as Gradle dependencies

- **Catalog:** the version catalog gets the two jars as libraries, `robolectric-android-all-36` and `robolectric-android-all-37`, next to `robolectric`.
- **Configuration:** `configureAndroidUnitTests()` creates a non-transitive configuration `robolectricRuntime` with both.
- **Task:** a `Sync` task `prepareRobolectricRuntime` copies them into `build/robolectric-runtime`.
- **Test tasks:** every unit test task depends on that task and declares the directory as an input with the classpath normaliser. It sets the system properties `robolectric.offline=true` and `robolectric.dependency.dir` to the directory.

In offline mode Robolectric reads `android-all-instrumented-<version>.jar` only from that directory. A missing level therefore fails loudly instead of downloading.

Alternatives considered:

- **`actions/cache` on `~/.m2/repository/org/robolectric`:** rejected, because a cache miss still downloads inside the tests, without retries.
- **Committing the jars:** rejected, because of their size, about 150 MB each.

### D2 `MainDispatcherRule`

The rule is a `TestWatcher` in `app/src/test`:

- `starting` sets `Dispatchers.Main` to an `UnconfinedTestDispatcher`;
- `track(viewModel)` registers a view model and returns it;
- `finished` cancels the `viewModelScope` of every tracked view model, then resets `Dispatchers.Main`.

The ten classes use the rule with `@get:Rule(order = 0)` instead of their own `setMain` and `resetMain`, and wrap the view models they create in `track`. JUnit runs `@Before` and `@After` inside the rules, so the rule finishes after a class's `@After`. The view models therefore stop after the test app is closed, but before `Dispatchers.Main` is reset, so no work of one test reaches the next one's `setMain`. A view model's flow that touches the closed database in between fails on its own background thread, as before this change, and is then cancelled.

## Risks / Trade-offs

- **Updating Robolectric** may need new runtime jar versions. The tests then fail with Robolectric's offline message naming the expected jar, and `CONTRIBUTING.md` explains how to update the catalog.
- **The Gradle cache in CI grows** by about 300 MB. It is restored as one archive, which is faster than two downloads from Maven.

## Test strategy

- **Runtime jars:** the full `./gradlew check` runs with the offline properties, so any missing jar fails it. Locally, one run with `~/.m2/repository/org/robolectric` moved aside confirms that the tests no longer need it.
- **Dispatchers:** the ten classes pass with the rule. A test of the rule itself checks that a tracked view model's scope is cancelled when the test finishes, and that `Dispatchers.Main` is reset afterwards.
- **CI:** two consecutive green runs on `main`.

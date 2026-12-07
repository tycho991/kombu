# Contributing to Kombu

Kombu aims for high code quality from the first line. The build enforces it: every quality gate below runs in one command, locally and in CI, and a change is only done when all gates are green.

## Before you start

- Kombu is developed spec-first with [OpenSpec](https://github.com/Fission-AI/OpenSpec). Every larger feature starts as a change under [`openspec/changes/`](openspec/changes/) (propose, apply, archive). Read [`openspec/config.yaml`](openspec/config.yaml) for the product context, fixed decisions and design rules R1–R7.
- Code, comments, commit messages, docs and specs are written in English.
- Never commit anything personal: no server URLs, account names, credentials, store names or private recipes.
- New dependencies need a license compatible with GPL-3.0-or-later and must work without Google Play Services.

## Toolchain

- JDK 21 (pinned in [`mise.toml`](mise.toml); `mise install` sets it up)
- All modules compile to Java 21 bytecode, which dav4jvm requires; Android's D8 dexes it for the minimum SDK.
- Android SDK command-line tools with the platform from `compileSdk` in [`gradle/libs.versions.toml`](gradle/libs.versions.toml)

The [README](README.md#building) describes the setup.

## Commands

| Command | What it does |
|---|---|
| `./gradlew build` | Compiles everything, runs all tests and **all quality gates**. This is the check command; CI runs the same. |
| `./gradlew detektFormat` | Fixes formatting findings that can be corrected automatically (run per module, e.g. `./gradlew :app:detektFormat`, or `./gradlew detektFormat` for all). |
| `./gradlew :dokkaGenerate` | Generates the HTML API documentation of the pure Kotlin modules into `build/dokka/html/`. |
| `./gradlew :sync:connectedDebugAndroidTest` | Runs the task sync smoke test on a running emulator or device (ical4j, dav4jvm and Room on Android's runtime). CI does not run it; run it when the CalDAV or iCalendar libraries change. |
| `./gradlew :app:assembleRelease` | Builds the release APK, signed if `keystore.properties` exists (see the README). `-Pkombu.version=<version>` sets the version (see [Releases](#releases)). |

Reports are written to each module's `build/reports/` directory (`tests/`, `kover/`, `detekt/`, `lint-results-*.html`).

## Branches and releases

### Branches

- Work happens on `dev`. CI runs on every push and pull request.
- `main` holds reviewed states, the candidates for stable releases. It changes only by a pull request from `dev` with green CI, merged with a merge commit, and only at a commit that carries a dev tag.
- Neither commits nor merges need the maintainer's approval. Stable releases do.

AI agents follow the same rules; [AGENTS.md](AGENTS.md#branches-and-releases) states them for them.

### Releases

A release is a tag. The workflow [`release.yml`](.github/workflows/release.yml) builds and publishes it, and Kombu's updater picks it up on the phones that follow its channel.

| Kind | Tag | Branch | Published as | Approval |
|---|---|---|---|---|
| Stable | `v<major>.<minor>.<patch>`, e.g. `v0.2.0` | `main` | release | the maintainer, in the environment `release` |
| Dev | `v<major>.<minor>.<patch>-dev.<n>`, e.g. `v0.2.0-dev.3` | `dev` | pre-release | none |

- **Version numbers.** Dev versions are pre-releases of the *next* stable version: `0.2.0-dev.1 < 0.2.0-dev.2 < 0.2.0`. Minor and patch stay below 100, and n runs from 1 to 98. The version code is `(10000·major + 100·minor + patch)·100 + s`, with s the dev number or 99 for stable.
- **Before a dev tag:**
  - CI is green on the commit.
  - A code review at level high covers everything since the previous dev tag.
  - Every important finding is fixed or rejected with a reason.
  - The tag is annotated, and its message summarizes the review: its level, its findings and what became of them. It becomes the pre-release's notes.

  ```sh
  git tag -a v0.2.0-dev.3 -F review-summary.txt && git push origin v0.2.0-dev.3
  ```
- **Stable release:**
  1. Merge the pull request `dev` → `main` at a dev-tagged commit.
  2. Push `vX.Y.Z` on `main`.
  3. The run builds the APK and then waits. Publishing happens only when the maintainer approves the `sign` job in GitHub (Actions → the run → "Review deployments").
- **What the workflow does:**
  - The `build` job runs all checks and builds an unsigned APK without any secret.
  - The `sign` job runs no project code. It signs with `apksigner` and checks that the certificate matches [`config/release-certificate.sha256`](config/release-certificate.sha256).
  - It publishes `kombu-<version>.apk`, whose SHA-256 digest GitHub shows on the release.

### Setting up releases once

1. **Create the release keystore** as described in the [README](README.md#signed-release-apk) and back it up outside this machine.
2. **Commit the certificate fingerprint** (public information):

   ```sh
   keytool -list -v -keystore ~/keys/kombu-release.jks -alias kombu \
     | sed -n 's/^.*SHA256: //p' | tr -d ':' | tr 'A-F' 'a-f' > config/release-certificate.sha256
   ```
3. **Create the environments** `release` (required reviewer: the maintainer, deployment tags `v*.*.*`) and `dev-release` (no reviewer, deployment tags `v*.*.*-dev.*`).
4. **Set the four secrets in both environments.** `gh secret set` reads each value from standard input, so nothing lands in the shell history:

   ```sh
   for env in release dev-release; do
     base64 -w0 ~/keys/kombu-release.jks | gh secret set RELEASE_KEYSTORE --env "$env"
     gh secret set RELEASE_KEYSTORE_PASSWORD --env "$env"
     gh secret set RELEASE_KEY_ALIAS --env "$env"
     gh secret set RELEASE_KEY_PASSWORD --env "$env"
   done
   ```
5. **Repository settings:**
   - a ruleset for `main`: pull request required, the check "Build and check" required, no force push, no deletion;
   - **immutable releases** switched on, so that no published APK can be replaced.

   `gh api repos/{owner}/{repo}/rulesets` and `gh api repos/{owner}/{repo}/environments` show what is set up.

### Setting up the bug reporter

Kombu can send bug reports and wishes as GitHub issues, signed in with the user's own GitHub account through a GitHub App (change `in-app-bug-reporter`). Two Gradle properties in `gradle.properties` configure it:

- `kombu.reportRepository`: the repository the issues go to, `owner/name`;
- `kombu.reportClientId`: the client ID of the GitHub App that signs in.

**Without a client ID there is no reporter:** `BuildConfig.REPORTER` is false, the account screen shows no switch for reports, and Kombu never contacts GitHub for them. A fork that wants its own reporter sets both properties and creates its own GitHub App once:

1. On github.com, open Settings → Developer settings → GitHub Apps → New GitHub App.
2. Give it a name and a homepage URL (the repository will do). Leave the callback URL empty and switch the webhook off.
3. Tick **Enable Device Flow**.
4. Under repository permissions, set **Issues** to **Read and write**. Nothing else is needed.
5. Create the app, then **install it on the report repository only**.
6. Copy the client ID (it starts with `Iv`) into `kombu.reportClientId`. The device flow needs no client secret, so none is created or committed.

The issue forms in `.github/ISSUE_TEMPLATE/` and the workflow `label-reports.yml` label reports by the hidden marker on their last line, since users without push access cannot set labels themselves.

## Quality gates

| Gate | Rule | Enforced by |
|---|---|---|
| Unit tests | All tests pass. | Gradle `test` |
| Coverage | Per module, generated code excluded: pure modules and build-tooling modules ≥ 90 % lines and ≥ 80 % branches; `data` and `sync` ≥ 80 % lines and ≥ 70 % branches; `app` ≥ 70 % lines. | Kover (`koverVerify`) |
| Static analysis | Zero findings, no baseline. | detekt |
| Formatting | One standard (ktlint rules), checked in every module and in the build scripts. | detekt with ktlint rules |
| Suppressions | Every `@Suppress` needs a comment on the same or the preceding line that explains why. | Kombu's detekt rule `UnjustifiedSuppression` |
| Warnings | Kotlin compiler warnings and Android Lint warnings fail the build. | `allWarningsAsErrors`, Lint `warningsAsErrors` |
| Public API | The pure modules use explicit API mode, and every public declaration has KDoc. | Kotlin compiler, detekt |
| UI text | No user-visible text in code: strings come from resources, English in `values/`, German in `values-de/`, and every string is translated. | Kombu's Lint check `HardcodedComposeText`, Lint `MissingTranslation` |
| Module boundaries | Dependencies only run `app → sync → data`, and any module → the pure modules. The pure modules have no Android dependency. | Convention plugins in `build-logic` |
| No Play Services | No artifact from `com.google.android.gms` or `com.google.firebase`, not even transitively. | `checkForbiddenDependencies` |

The gates are specified in the `code-quality`, `build-system` and `localization` specs. Loosening one (a lower threshold, a disabled rule) is a change to those specs and must be proposed as such, never done silently.

## Dependencies from JitPack

dav4jvm, the CalDAV library, is published only through JitPack. `settings.gradle.kts` allows JitPack for the group `com.github.bitfireAT` and nothing else (`exclusiveContent`); any other dependency must come from Google's or Maven Central's repositories. Pin a release tag, never a commit or `-SNAPSHOT`.

## Writing tests

- Coverage is a floor, not the goal. Test behaviour with real assertions; a test that only executes code without checking its result does not count as a test in review.
- Parsers and API clients live in the pure Kotlin modules and are tested on the JVM with JUnit Jupiter, using fixtures.
- Classes annotated with `@Serializable` are data transfer types without own logic. Their code is generated by kotlinx.serialization and does not count towards coverage; put parsing and validation logic elsewhere, where it is tested.
- Tests that need a Cookbook server use `FakeCookbookServer` from the test-support module [`test-cookbook-server`](test-cookbook-server/): a Cookbook in memory behind `MockWebServer`, which tests change like a web-interface user and which injects failures. Depend on it only with `testImplementation(project(":test-cookbook-server"))`. It is pure Kotlin and held to the thresholds of the pure modules.
- Tests that need a CalDAV server use `FakeCalDavServer` from [`test-caldav-server`](test-caldav-server/) in the same way: task lists, ETags, `412` for stale writes and injected failures. A test module that talks to it through `CalDavClient` on the JVM also needs `testRuntimeOnly(libs.xpp3)`, dav4jvm's XML pull parser, which the APK leaves out because Android has its own.
- Compose UI is tested on the JVM with Robolectric (`app/src/test/`). Check texts per language with `@Config(qualifiers = "de")`.
- Robolectric runs offline. Its Android runtime jars (`android-all-instrumented`, one per SDK level the tests use) are pinned in `gradle/libs.versions.toml` and resolved by Gradle into `build/robolectric-runtime`. After a Robolectric update, a test that fails with Robolectric's offline message names the jar it expects: put that version into `robolectricAndroidAll36`/`robolectricAndroidAll37` (or add a level in `AndroidUnitTestConfiguration.kt`).
- Behaviour that needs a real device or emulator is named in the change's design as part of its test strategy.

## Database schema

Kombu's database (`data`, Room, file `recipes.db`) holds the recipes and the chosen task lists. It exports its schema to [`data/schemas/`](data/schemas/), and the files are checked in. Schema tests (`RecipeDatabaseTest`, `TaskDatabaseTest`) migrate every version and compare the result with the exported schema.

To change the schema:

1. Change the entities and raise the `version` in `KombuDatabase`.
2. Build once (`./gradlew :data:assembleDebug`); Room writes the new `<version>.json` next to the old ones.
3. Add a migration and a test with `MigrationTestHelper` that migrates a database from the previous version and checks that pending local changes survive.
4. Commit the new schema file together with the change.

Never add a destructive migration fallback: the database holds changes that are not on the server yet.

## Suppressing a finding

Fix the finding if you can. If a suppression is the right call, put the reason directly above it:

```kotlin
// The value is defined by the Cookbook API and documented there.
@Suppress("MagicNumber")
private const val DEFAULT_PAGE_SIZE = 50
```

## Lint checks that are switched off

A few Android Lint checks are disabled on purpose, see `AndroidLintConfiguration.kt` in `build-logic`:

- Checks that report newer versions of libraries, the Android Gradle Plugin or the SDK (`GradleDependency`, `AndroidGradlePluginVersion`, `NewerVersionAvailable`, `OldTargetApi`). They depend on the date of the build, not on the code. Version updates are deliberate changes.
- `ObsoleteLintCustomCheck`. It reports lint checks bundled in third-party libraries that were built against an older Lint API. It is about other projects' code, not Kombu's.

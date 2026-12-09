# Tasks

## 1. Report model and error log entries (`bug-report`, pure Kotlin)

- [x] 1.1 Create the module `bug-report` (pure Kotlin/JVM, the same convention plugins and quality gates as `release-client`, with kotlinx.serialization), with `Module.md`. Add it to `settings.gradle.kts` and the module layers in `build-logic`. Verify that `./gradlew :bug-report:check` runs green on the empty module.
- [x] 1.2 Add `AppState` with only enums, numbers and system strings (design D6), with KDoc. It covers:
  - areas;
  - screen keys for every route type and the login flow;
  - channel and build type;
  - sync outcome per area;
  - pending and conflict counts.

  Verify with JVM tests:
  - every screen key and area has a stable English text;
  - the type has no field that takes free text from user data, checked by a test that lists the declared properties and their types.
- [x] 1.3 Add `ErrorEntry` (time, area, kind as Problem, Exception or Crash, frames) and `ErrorEntry.of(throwable, area, kind, time)`, with KDoc (design D7). Verify with JVM tests for spec error-log "Contents of an entry" and "No personal data in the log":
  - only frames under `io.github.tycho991.kombu.`, at most 8, also from causes;
  - at most 5 cause classes;
  - a problem with status 503;
  - exceptions whose messages hold `cloud.example.org` and `Lentil soup` leave neither in the serialized entry.
- [x] 1.4 Add `ErrorLog` (ring of 50, newest last, newest crash) and its JSON form with `decode` that yields an empty log for unreadable input, with KDoc. Verify with JVM tests:
  - the 51st entry drops the oldest;
  - a round trip keeps all fields;
  - broken, empty and foreign JSON give an empty log.
- [x] 1.5 Add `Report` (kind, title, description, optional state, optional log) and `IssueText.of(report)` → title and Markdown body, in English, with the layout and the last-line marker of design D5, and KDoc. Verify with JVM tests for spec bug-reporting "The issue text":
  - bug with state and log: the order of the sections, folded, and the marker `bug`;
  - wish without either: the marker `wish`;
  - user text with `<details>` and a fake marker in the middle leaves the real marker last;
  - a "no personal data" test renders a state built while fixture names (`alex`, `cloud.example.org`, `Weekly`) are in use and asserts their absence.

  Run `./gradlew :bug-report:check`: coverage of at least 90 % lines and 80 % branches, with detekt, ktlint and Dokka green.

## 2. GitHub protocol (`github-client`, pure Kotlin)

- [x] 2.1 Create the module `github-client` (pure Kotlin/JVM, like `release-client`: OkHttp in the API, kotlinx.serialization, MockWebServer for tests), with `Module.md`. Add it to `settings.gradle.kts` and the module layers. Verify that `./gradlew :github-client:check` runs green on the empty module.
- [x] 2.2 Add the device flow (design D2), with KDoc:
  - `requestCode(clientId)`;
  - `awaitToken(clientId, code, repositoryId, clock, delay, cancelled)`, with the outcomes Token, Denied, Expired, Refused and Unreachable;
  - `refresh(clientId, refreshToken)`.
  - `Accept: application/json`; base URLs injectable for tests.

  Verify with MockWebServer tests in virtual time:
  - `authorization_pending` twice, then a token;
  - `slow_down` raises the interval, both with and without an interval in the answer;
  - `expired_token`, `token_expired` and `bad_verification_code` → Expired;
  - `access_denied` → Denied;
  - `device_flow_disabled` and `incorrect_client_credentials` → Refused;
  - `expires_in` reached without an answer → Expired;
  - cancelling stops the polling;
  - token answers with and without expiration;
  - a successful refresh, and `bad_refresh_token`;
  - IOException → Unreachable.
- [x] 2.3 Add `repositoryId(owner/name)` (unauthenticated), `login(token)` (`GET /user`) and `createIssue(token, repository, title, body)` with the outcome mapping of design D4 (Created(number, url), Unauthorized, Refused, IssuesDisabled, Unreachable, Offline), the pinned `X-GitHub-Api-Version`, and KDoc. Verify with MockWebServer tests:
  - 201 with `number` and `html_url`;
  - 401, 403, 404, 410, 422, 500 and 503;
  - an unreadable body;
  - a timeout;
  - the request carries only `title` and `body` and the expected headers.

  Run `./gradlew :github-client:check`: coverage of at least 90 % lines and 80 % branches, with detekt, ktlint and Dokka green.

## 3. Build configuration and repository side

- [x] 3.1 Read `kombu.reportRepository` and `kombu.reportClientId` in build-logic next to `kombu.updateRepository`, giving `BuildConfig.REPORT_REPOSITORY`, `REPORT_CLIENT_ID` and `REPORTER` (true only when both are non-blank, in debug and release; design D11). Set `kombu.reportRepository=tycho991/kombu` in `gradle.properties`, and leave the client ID empty for now. Verify:
  - a build-logic test, or the existing build-logic test approach, shows `REPORTER` false without a client ID and true with both;
  - `./gradlew assembleDebug` succeeds.
- [x] 3.2 Add `.github/ISSUE_TEMPLATE/bug.yml`, `feature.yml` and `config.yml` (`blank_issues_enabled: true`) with the fields of design D10 and the labels `bug` and `enhancement`. Verify:
  - the YAML parses (`python3 -c "import yaml; …"`);
  - after the push, the "New issue" page on github.com offers both forms and a blank issue.
- [x] 3.3 Add `.github/workflows/label-reports.yml` (`on: issues: types: [opened]`, `permissions: issues: write`, body through an environment variable, matching the last-line marker, `gh issue edit --add-label`; design D10). Verify:
  - `actionlint`, or the repository's existing workflow lint if any, passes;
  - the script is shown by a local dry run against sample bodies: `bug`, `wish`, no marker, and a marker not on the last line.
- [x] 3.4 Update CONTRIBUTING.md with:
  - the two Gradle properties;
  - how a fork sets up its own GitHub App (Issues read and write, device flow on, install on the repository);
  - that without a client ID there is no reporter.

  Verify that the section exists and names both properties.

## 4. Error log on the device (`data`, `sync`, `app`)

- [x] 4.1 Add `ErrorLogStore` in `data`: a JSON file in `noBackupFilesDir`, synchronous temp-file-and-rename writes under a lock, an unreadable file → empty and deleted, `record(entry)`, `entries()` and `newestCrash()` (design D7). Exclude the file from backups the same way as the credentials. Verify with Robolectric tests:
  - entries survive a new store instance;
  - an unreadable file gives an empty log;
  - 51 records keep 50;
  - concurrent records from two threads lose nothing.
- [x] 4.2 Record failed sync runs: `SyncRunner.run()` records one entry per area result that is `Failed`, with the problem kind and status. Verify with `sync` tests:
  - offline shopping → one entry, area shopping, kind offline;
  - recipe server error 503 → area recipes with status 503;
  - a successful run → no entry.
- [x] 4.3 Review the existing `catch` blocks in `app`, `data` and `sync`. Record an Exception entry where Kombu gives up an action (examples in design D7), and leave catches that are normal control flow alone. Note each decision in the commit message. Verify with a test per recorded site that is already under test. For example, a failing update install records an entry with area updates.
- [x] 4.4 Install the crash handler in `KombuApplication.onCreate`. It records a Crash entry synchronously through a store created without the `AppContainer`, swallows its own failures, and calls the previous handler. Verify with a Robolectric test that calls the handler directly with a fake previous handler:
  - the crash entry is on disk;
  - the previous handler is called;
  - a failing store still calls the previous handler.

  Run `./gradlew :data:check :sync:check :app:check` green.

## 5. GitHub sign-in and the section "App" (`app`)

- [x] 5.1 Add `GitHubAccountStore`: a DataStore `github_account` excluded from backups, tokens encrypted with AES-GCM under their own Keystore alias through `SecretKeySource`, with expiry times and login, deleted when it cannot be decrypted (design D3). Verify with Robolectric tests:
  - a round trip;
  - an undecryptable value → signed out;
  - signing out of Nextcloud leaves it untouched.
- [x] 5.2 Add `ReportPreferences` (switch, prompted crash time) and the switch in `AppSection`, shown only when `BuildConfig.REPORTER` is true. While signed in to GitHub, show the GitHub login and "Sign out of GitHub". Signing out deletes the store and shows the revoke address. Add strings in `values/` and `values-de/`. Verify with compose tests for spec bug-reporting:
  - "Turning the reporter on": default off, and on → button;
  - "Builds without a report target": no switch;
  - "Signing out of GitHub".

## 6. Report button, sheet, preview and sending (`app`)

- [x] 6.1 Add `ReporterHost` around the content of `KombuApp`, above the switch between login and navigation. It draws the button (40 dp, right edge at half height, 60 % opacity, content description) while the reporter is on, and captures the screen key from the top route type or the login step when tapped (design D6, D8). Add the strings. Verify with compose tests:
  - the button on a signed-in screen, in cooking mode and on the login screen;
  - no button with the switch off;
  - the captured screen key for the shopping list and the recipe editor.
- [x] 6.2 Add the snapshot sources that fill `AppState`: `BuildConfig`, `Build`, the app locale, the sign-in state, and the last sync outcome, time and counts per area from the sources of the status light. Verify with a Robolectric test:
  - two pending shopping items and an offline shopping sync appear in the state;
  - with fixture account `alex` on `cloud.example.org` and the list `Weekly`, none of these strings appears in the rendered state.
- [x] 6.3 Add `ReportDraftStore` (DataStore `report_draft`, saved on every change, removed after sending or discarding) and the report sheet as a full-screen dialog:
  - kind, title, description (at most 10 000 characters);
  - checkboxes for state and log, defaulting per kind;
  - discard.

  Add the strings. Verify with compose tests for "The report sheet", "App state and error log are optional" and "Drafts survive":
  - blank title → no send;
  - wish → both off;
  - draft kept after closing and after a recreated view model;
  - discard empties it.
- [x] 6.4 Add the preview with the full issue text from `IssueText` and the public note, and back to the draft. Verify with compose tests for "Preview before sending": the preview shows the title, the description, "App state" and "Error log", and back sends nothing and keeps the draft.
- [x] 6.5 Add the sign-in step in `ReporterViewModel` (design D2, D8):
  - repository ID, code request, copy to clipboard, open the verification page;
  - polling with cancel;
  - then read the login and store the account.
  - Refresh shortly before expiry, or once after a 401; a refused refresh asks to sign in again.

  Add the strings. Verify with compose tests and a fake client for "Signing in to GitHub" and "The GitHub sign-in stays":
  - the code is shown and copied, and the browser intent is sent;
  - denied and expired keep the draft;
  - a stored account sends without signing in;
  - a refused refresh asks to sign in again.
- [x] 6.6 Add sending and the result: the issue number and "Open issue", draft removed; every failure reason of design D4 shown, with the draft kept and a retry; nothing in the background. Add the strings. Verify with compose tests and a fake client for "Sending a report" and "A failed send keeps the draft": success; offline; 410; 422; 503; and that no work is scheduled after a failure.
- [x] 6.7 Add the crash prompt: checked once per start in `MainActivity` (reporter on, newest crash newer than the prompted time). Store the prompted time when it is shown; accepting opens the sheet as a bug with state and log. Add the strings. Verify with compose tests for "Crash prompt at the next start": after a crash; declined and not shown again; reporter off → no prompt.
- [x] 6.8 Update the README: the feature, that it is off by default, what a report contains and never contains, and that a GitHub account is needed. Run `./gradlew check` green (coverage, detekt, ktlint, Android Lint, warnings as errors, no new baseline).

## 7. Integration checks

- [x] 7.1 Run `./gradlew check` and `openspec validate in-app-bug-reporter --strict`; both are green.
- [x] 7.2 The maintainer creates the GitHub App (Issues read and write, device flow on, installed on this repository only) and gives the client ID. Then put it into `gradle.properties` and check on the Pixel, with the maintainer's OK:
  - a real device-flow sign-in;
  - send a bug with state and log, and a wish; check the text, folding and labels on github.com, then close the test issues;
  - a forced crash in a debug build and the prompt at the next start;
  - sign out and sign in again;
  - the button's look over the input bars and in cooking mode;
  - if an account without push access is available, one send from it, which checks `repository_id` and the workflow labels.

  Result (2026-12-08): the GitHub App exists and its client ID is set. On the Pixel 8 (Android 17), the first sign-in on github.com succeeded, but Kombu said that GitHub could not be reached: one failed poll while Kombu was in the background ended the sign-in. Since f40d11c a poll that does not reach GitHub no longer ends it (design D2, D12). After that fix the sign-in worked, and a bug with app state and error log arrived as issue #2, with the right text and folding and without personal data. Its labels come from the workflow, which runs only from `main`; the workflow's script, run locally on the body of #2, finds the marker `bug`. The maintainer decided to skip the rest: the wish, the forced crash, signing out and in again, the button's look, and a send from an account without push access. The labels and the issue forms are checked on github.com after the next merge into `main`.

## Workflow follow-up

- Code review at level high over everything since the previous dev tag; fix or reject every important finding with a reason.
- Publish a dev release by the rules of AGENTS.md.
- Archive the change with `/openspec-archive-change in-app-bug-reporter` and update the status doc.
- Later, possibly: screenshots via the browser after sending, if GitHub ever offers attachments through its API.

# Design

## Context

See proposal.md for the motivation and scope, and the specs `bug-reporting` and `error-log` for the behaviour.

What exists today and shapes the approach:

- **The section "App" on the account screen** (`AppSection`, from the active change `app-updates`) holds the version and the update controls. Its preferences live in a DataStore (`UpdatePreferences`).
- **The build already reads a repository from Gradle properties:** `kombu.updateRepository` becomes `BuildConfig.UPDATE_REPOSITORY` in `ReleaseVersion.kt` of build-logic.
- **`release-client` talks to the GitHub REST API without signing in**, with the app's OkHttp client and kotlinx.serialization.
- **Secrets are stored encrypted** with AES-GCM under a key from `SecretKeySource` (Android Keystore) in a DataStore that backups exclude (`CredentialStore`, design D8/D9 of nextcloud-login).
- **Errors are mostly values, not exceptions.** A sync run returns `SyncResult.Failed(SyncProblem)` per area through `SyncRunner.run()`, where `SyncProblem` is offline, server error with status, credentials rejected, Cookbook missing, or Cookbook too old.
  - There are about 40 `catch` sites in `app`, `data` and `sync`, most of them in the updater.
  - Kombu writes almost no log: one `Log.w` in cooking mode.
- **Navigation:** `KombuApp` switches between the login flow and the signed-in navigation (`NavDisplay` over typed `Route`s). Route parameters carry IDs and shared text, so only the route type may describe a screen.
- **Modules:** they may depend only in the direction `app` → `sync` → `data` → pure modules. Pure modules need 90 % line and 80 % branch coverage, `data` and `sync` 80/70, and `app` 70.

## Goals / Non-Goals

**Goals:**

- Personal data stays out of the app state and the error log **by construction**: through types and recording rules, not by filtering text afterwards.
- One place in the UI hosts the reporter, so that it covers every screen, signed in or not.
- Everything that talks to GitHub is a pure Kotlin client, tested on the JVM.

**Non-Goals:**

- No general logging framework, and no log levels below "error".
- No background work: no WorkManager job sends reports.
- No support for GitHub Enterprise or for other trackers. The repository is `owner/name` on github.com.

## Decisions

### D1 Two pure modules: `github-client` and `bug-report`

- **`github-client`** knows GitHub's HTTP protocol:
  - the device flow (code, polling, refresh);
  - the repository ID;
  - the signed-in user's login;
  - creating an issue.
- **`bug-report`** knows what a report is:
  - the report and app state models;
  - rendering an issue title and Markdown text;
  - error log entries, reducing a `Throwable` to an entry;
  - the ring buffer and its serialized form.
  - It has no HTTP code.
- The app joins the two.

Alternatives:

- *Extend `release-client`*: it is about releases and needs no sign-in. Mixing token handling into it would blur a small, finished module.
- *One module for both*: the report model would then pull in OkHttp without any need. Two small modules keep each test suite focused.

### D2 A GitHub App with the device flow, limited to one repository

Kombu registers as a **GitHub App**, not an OAuth App:

- An OAuth App can only ask for the scope `public_repo`, which lets the token write to every public repository of the user.
- A GitHub App's user token holds only the permissions that both the app and the user have, and only in repositories where the app is installed.
- The app gets the repository permission **Issues: read and write**, plus the mandatory metadata read. It is installed on this repository only.

The device flow needs no client secret, so nothing secret is in the APK:

1. `POST https://github.com/login/device/code?client_id=…` returns `device_code`, `user_code`, `verification_uri`, `expires_in` (900 s by default) and `interval` (5 s by default).
2. Kombu copies `user_code` to the clipboard, shows it, and opens `verification_uri` in the browser.
3. Kombu polls `POST https://github.com/login/oauth/access_token` with `client_id`, `device_code`, `grant_type=urn:ietf:params:oauth:grant-type:device_code` and `repository_id`. It sends `Accept: application/json` and never polls more often than `interval`.
   - `authorization_pending`: keep polling.
   - `slow_down`: use the interval given in the answer, or the current interval plus 5 s.
   - `expired_token`, `token_expired`, `bad_verification_code` or `incorrect_device_code`: the code expired.
   - `access_denied`: the user refused.
   - `device_flow_disabled`, `incorrect_client_credentials` or `unsupported_grant_type`: a configuration error. Kombu reports that GitHub refused the sign-in.
   - A poll that does not reach GitHub (no network, a server error, 408 or 429): keep polling, as RFC 8628 asks, and double the wait after each such poll, up to 15 s. The next answer brings the interval back. Android may cut Kombu's network for as long as the user stays in the browser, so failed polls never end the sign-in before the code runs out; the user can cancel at any time. Kombu says that GitHub could not be reached when the code runs out while the last poll failed, or when an expired answer follows a failed poll (that poll may have redeemed the code). An answer that is not GitHub's JSON, as from a captive portal, ends the sign-in at once with the same message.
   - Kombu never polls more often than every 5 s, RFC 8628's default, even if GitHub sends a shorter interval.
4. The answer holds `access_token` (`ghu_…`), and with token expiration on also `expires_in` (8 h), `refresh_token` (`ghr_…`) and `refresh_token_expires_in` (6 months).

**`repository_id`** limits the token further, to this one repository. Kombu reads the ID with an unauthenticated `GET /repos/{owner}/{repo}` at the start of each sign-in. If that fails, the sign-in fails with "GitHub could not be reached", rather than falling back to a broader token.

**Token expiration stays on.** GitHub documents that a refresh needs no client secret when the token came from the device flow:

- Kombu refreshes with `POST https://github.com/login/oauth/access_token` and `grant_type=refresh_token`.
- It refreshes shortly before `expires_in` runs out, or once after a 401.
- A refused refresh (`bad_refresh_token`, or an expired refresh token) means signing in again.

The polling loop takes a clock and a delay function, so that the tests run in virtual time. Waiting stops when the user cancels, when `expires_in` has passed, or when an answer ends it (see the list above).

Alternatives:

- *An OAuth App*: the token reaches too far.
- *A bot token in the APK*: public by definition, so abused within days.
- *A relay service*: breaks the fixed decision of no own backend.
- *Prefilled `issues/new` URLs in the browser*: considered in exploration. They lose the in-app preview and the direct result, and long app states hit URL length limits. The issue forms (D10) still give people on github.com the same structure.

### D3 The GitHub sign-in store

- **Storage:** a new DataStore file `github_account`, excluded from backups (the same rule as the Nextcloud credentials). It holds:
  - the access token and its expiry time;
  - the refresh token and its expiry time;
  - the GitHub login, read once with `GET /user` after signing in.
- **Encryption:** both tokens are encrypted with AES-GCM under their own Keystore alias, through the existing `SecretKeySource`. Data that cannot be decrypted is deleted and treated as signed out, as in `CredentialStore`.
- **Independence:** signing out of Nextcloud does not touch this store.
- **Sign-out** only deletes the store. Revoking on the server needs the client secret, so it is not possible, and Kombu shows the address `https://github.com/settings/apps/authorizations` where the user revokes it.

### D4 Creating the issue and mapping failures

`POST https://api.github.com/repos/{owner}/{repo}/issues`:

- **Headers:** `Accept: application/vnd.github+json`, `Authorization: Bearer <token>`, and `X-GitHub-Api-Version` pinned to a version that the REST documentation lists when this is implemented.
- **Body:** only `title` and `body`. Labels would be dropped silently for users without push access (D10).
- **Answer:** `201` returns `number` and `html_url`.

Failures map to the reasons in the spec "A failed send keeps the draft":

| Situation | Outcome |
|---|---|
| `IOException`, timeout | no network |
| `401` | refresh once and retry once; then ask to sign in again |
| `403`, `404` | GitHub refused the report (app not installed, access revoked, user blocked) |
| `410` | the repository takes no issues |
| `422` | GitHub refused the report (validation or spam) |
| `5xx`, unreadable answer | GitHub could not be reached |

- **Size limit:** GitHub caps the issue text at 65 536 characters. The sheet limits the description to 10 000 characters, and the app state is under 2 KB. 50 log entries with eight long frames each can come close to the limit, so `IssueText` leaves out the oldest entries until the body fits, and the log heading says how many it kept ("newest 40 of 50").
- **No automatic retry:** Kombu never resends by itself. A retry is always the user's tap, so a timeout after GitHub created the issue can at worst lead to a duplicate the user sees, never a silent one.

### D5 The issue text is English, made in code

The issue text is addressed to the project's tracker, not part of the UI, so it does not come from string resources. It reads the same whatever the app language is. This is a deliberate exception to R5, like the ICS property names Kombu writes. The sheet, the preview's frame and every message around them come from `values/` and `values-de/` as usual.

Layout, made by `bug-report`:

```
<description as the user wrote it>

<details><summary>App state</summary>

| Field | Value |
|---|---|
| App | 0.2.0-dev.12 (dev channel, release build) |
| Android | 15 (API 35) |
| Device | Google Pixel 8 |
| Language | de-DE |
| Screen | shopping / shopping list |
| Account | signed in |
| Sync | recipes ok 09:40Z; shopping offline 09:41Z; plan ok 09:40Z; household not used |
| Pending | recipes 0, shopping 2, plan 0, household 1 |
| Conflicts | shopping 1 |

</details>

<details><summary>Error log (3)</summary>

    2026-12-07T09:41:07Z shopping  offline
    2026-12-07T09:52:30Z household IllegalStateException
        at io.github.tycho991.kombu.data.tasks.ChoreRepository.tick(ChoreRepository.kt:61)
        ...
</details>

<!-- kombu-report: bug; app 0.2.0-dev.12 -->
```

Text the user wrote goes in unchanged. If it contains `<details>` or HTML comments, it still cannot fake the marker, because only the last line counts as the marker (D10).

### D6 The app state is typed so that no free text fits

`AppState` in `bug-report` has only:

- enums (area, screen key, channel, build type, sync outcome);
- numbers (API level, counts, epoch times);
- a few strings from the system: version name, Android release, `Build.MANUFACTURER`, `Build.MODEL`, the BCP 47 language tag.

There is **no field that could take a name from user data.** The app fills it from:

- `BuildConfig`, `Build`, and the app locale;
- **the screen key:** a `when` over the type of the top `Route`, mapped to a stable English key such as `recipe editor`, never its parameters. The login flow has its own keys;
- **sign-in:** `MainUiState` (signed in or not);
- **sync status:** the outcome and time of the last run per area, and the pending and conflict counts per area. These come from the same sources the status light uses: `SyncStatus` for recipes and the task and meal counts.

The button captures the screen key when it is tapped, before the sheet opens.

Alternative: *collect a free-form map of diagnostics and filter it*. Rejected: the guarantee would depend on every future field being reviewed.

### D7 The error log

**Entry** (in `bug-report`):

- time (UTC, epoch ms);
- area: recipes, shopping, plan, household, account, updates, app;
- kind, one of:
  - **Problem:** Kombu's problem kind and the HTTP status;
  - **Exception:** the exception's class name and at most 5 cause class names;
  - **Crash:** the same as Exception, marked as a crash.
- frames: at most 8 `class.method(File.kt:line)` from `Throwable.stackTrace` and its causes, kept only when the class name starts with `io.github.tycho991.kombu.`.

`Throwable.message`, `localizedMessage` and `toString()` are never read. A unit test records exceptions whose messages hold a host name and a recipe name and asserts that neither appears in the serialized log.

**Storage:**

- `ErrorLogStore` in `data`, so that `sync` can record without depending on `app`.
- It keeps one small JSON file in `noBackupFilesDir`, serialized by `bug-report`.
- **Writes** go to a temporary file and are renamed into place under a lock. They are synchronous, because the log is tiny and a crash must be on disk before the process ends.
- **Reads** of an unreadable file yield an empty log and delete the file.
- **Ring buffer:** 50 entries, oldest dropped.

**Recording points:**

- **Sync:** `SyncRunner.run()` records every area result that is `Failed`.
- **Caught exceptions:** the catch sites where Kombu gives up an action, found by reviewing the existing `catch` blocks (task 4.3). Examples: an update install that fails, a link import that cannot load, an image that cannot be stored, the cooking-start record. Catches that are normal control flow are not recorded, such as a cancelled coroutine or parsing that falls back on purpose.
- **Crashes:** `KombuApplication.onCreate` installs a default uncaught-exception handler. It records a crash entry synchronously, without touching the `AppContainer` (which may itself be what failed), and then calls the previous handler, so that Android still shows its crash dialog and ends the process.

Recording happens whether or not the reporter is on. The log never leaves the device except inside a confirmed report.

Alternatives:

- *An in-memory log only*: it loses exactly the crash it should report.
- *A database table in Room*: needs a migration for a tiny ring, and a crash may occur during database work.
- *Logcat*: unreadable for apps without special permission, and not structured.

### D8 One reporter host around everything

A `ReporterHost` composable wraps the content of `KombuApp` above the switch between the login flow and the signed-in navigation. While the reporter is on, it draws the button:

- 40 dp, aligned to the right edge at half height, at 60 % opacity;
- with a content description from resources;
- with window insets respected.

The report UI is a full-screen dialog owned by the host, not a navigation route:

- a route would change the screen being reported;
- the login flow has no `NavDisplay`;
- the button is hidden while the dialog is open.

```
 Draft --send--> Preview --confirm--> [signed in?] --no--> SigningIn
   ^                |                     | yes             | allowed
   |              back                    v                 v
   +----------------+                  Sending <------------+
   |                                      |
   +---- Failed(reason) <-----------------+
                                          |
                                          v
                                      Sent(number, url) --> draft removed
```

`ReporterViewModel` holds this state. It takes:

- the GitHub client, the sign-in store and the draft store;
- the error log;
- a clock;
- a function that opens URLs, and one that copies text.

### D9 Drafts and preferences

- **The reporter switch:** a DataStore `report_preferences`, which also holds the time of the last crash that was prompted.
- **The draft:** kind, title, description and the two checkboxes, in a DataStore `report_draft`.
  - It is saved on every change, so that a crash or the end of the process keeps it.
  - It is removed after a successful send, or when the user discards it.
- **The crash prompt:**
  - `MainActivity` asks the host to check once per start: reporter on, and the log's newest crash entry newer than the stored prompted time.
  - The prompted time is stored when the prompt is shown, whether it is accepted or declined, so it appears once per crash.

### D10 The repository side

- **`.github/ISSUE_TEMPLATE/bug.yml`** and **`feature.yml`:** issue forms with a description, and for a bug also fields for the app version, the Android version and the device. They apply the labels `bug` and `enhancement` themselves: forms may set labels, because GitHub applies the template's labels.
- **`config.yml`** keeps `blank_issues_enabled: true`.
- **`.github/workflows/label-reports.yml`** runs `on: issues: types: [opened]` with `permissions: issues: write` and no other secret:
  - it reads the last line of the issue body from an environment variable (never interpolated into the script, against script injection);
  - it matches `<!-- kombu-report: (bug|wish);`;
  - it adds `bug` or `enhancement` with `gh issue edit`.
  - Both labels exist in every new repository by default.

### D11 Build configuration

- **Properties:** `kombu.reportRepository` (`owner/name`) and `kombu.reportClientId` become `BuildConfig.REPORT_REPOSITORY` and `BuildConfig.REPORT_CLIENT_ID`, configured next to the update repository in build-logic.
- **`BuildConfig.REPORTER`** is true when both are non-blank. It is in debug builds too, so that the maintainer can test without a release.
- **What lands in this repository:**
  - `gradle.properties` gets `kombu.reportRepository=tycho991/kombu` now;
  - the client ID follows once the maintainer has created the GitHub App;
  - until then the reporter is simply absent.

### D12 Offline behaviour and failure modes

| Situation | Behaviour |
|---|---|
| No network when the button is tapped | the sheet opens normally; the draft is saved |
| No network at sign-in | "GitHub could not be reached"; draft kept |
| Network lost while polling, for example while Kombu is in the background | keep polling with a growing wait until the code runs out (D2), then "GitHub could not be reached"; the user can cancel |
| No network at send | "No network"; draft kept; no retry by itself |
| App ended during sign-in | the next attempt starts a new device flow; draft kept |
| App ended during send | draft kept; if GitHub created the issue anyway, the user sees it on GitHub; a retry may duplicate it |
| Token expired | refresh by itself (D2) |
| Access revoked on github.com | 401 after refresh: ask to sign in again |
| Crash in the crash handler | caught and ignored inside the handler; the previous handler still runs |
| Log file unreadable | empty log, file deleted |

## Risks / Trade-offs

- **The user writes personal data into the description** → the preview shows the full text with the note that issues are public. Kombu cannot judge free text.
- **A new field is added to the app state later and leaks data** → the types allow only enums, numbers and system strings (D6), and the "no personal data" tests render a state built with distinctive fixture names and assert that they are absent.
- **A user token on the device is stolen** → it can only create and edit issues in Kombu's repository (D2), and it expires after 8 hours unless refreshed.
- **`repository_id` might not be accepted for users who are not collaborators** → the device check with an account without push access verifies it (task 7.2). If GitHub rejects it, Kombu drops the parameter. The token is then still limited to the repositories where the app is installed (only this one). Neither the spec nor the approach changes.
- **The device page or the polling errors change at GitHub** → unknown errors map to "GitHub refused the sign-in", and the draft is kept.
- **Duplicate issues after a timeout** → accepted. They are visible and rare.
- **The workflow labels an issue whose user faked the marker** → harmless: it only adds `bug` or `enhancement`.
- **The report button covers content at the right edge** → it is small, semi-transparent and off by default. The person who turns it on wants it.

## Migration Plan

- **Additive:**
  - two new pure modules;
  - new DataStore files and a new log file;
  - the switch off by default.
  Nothing existing migrates.
- **Rollback:** remove the client ID from `gradle.properties`, and the next build has no reporter. Stored tokens and drafts stay unused on devices.

## Test strategy

- **`github-client` (JVM, MockWebServer):**
  - the device code request;
  - polling through `authorization_pending`, `slow_down` (the interval grows), `expired_token`, `access_denied`, configuration errors, polls that do not reach GitHub (the wait doubles, and the polling goes on until the code runs out), and an answer that is not GitHub's JSON (the sign-in ends);
  - the token answer with and without expiration;
  - refresh, and a refused refresh;
  - the repository ID and the user login;
  - issue creation with 201, 401, 403, 404, 410, 422, 5xx, a broken body and a timeout.
  - Virtual time for the polling.
  - Target: 90 % lines and 80 % branches.
- **`bug-report` (JVM):**
  - rendering bug and wish texts, with and without the state and the log;
  - the marker;
  - the Markdown structure;
  - the screen and area keys;
  - reducing exceptions: own frames only, at most 8, causes, no message;
  - "no personal data" tests with fixture names in exception messages and in the inputs around the state;
  - the ring buffer at 50, and serialization round trips;
  - an unreadable form yields an empty log.
- **`data` (Robolectric):** `ErrorLogStore` file writes, survival across a new instance, an unreadable file, and concurrent records.
- **`sync`:** a failed run per area records one entry with the right area and kind, and a successful run records none.
- **`app` (Robolectric compose tests on the existing test base):**
  - the switch, and its absence without configuration;
  - the button on a signed-in screen and on the login screen;
  - the screen key captured;
  - the sheet's checkbox defaults per kind;
  - a blank title;
  - the preview content and back;
  - the sign-in steps with a fake client (code shown and copied, the browser intent, denied, expired);
  - send success with the number and the open action;
  - each failure keeping the draft;
  - the draft kept across a recreated view model;
  - the crash prompt once per crash, and not with the reporter off;
  - sign-out.
  - The uncaught-exception handler is tested by calling it directly with a fake previous handler.
- **Device (Pixel, with the maintainer's OK, after the GitHub App exists):**
  - a real sign-in with the device flow;
  - sending a bug and a wish, then checking text and labels on GitHub, and closing the test issues;
  - a forced crash in a debug build and the prompt at the next start;
  - the button's look over the input bars and in cooking mode.
  - If an account without push access is available, one send from it, which checks `repository_id` and the labels from the workflow.

# Proposal

## Why

Kombu is used every day by a household and by testers on the dev channel, but a fault only reaches the maintainer when someone remembers it later and describes it from memory. Crashes on other people's phones are never seen at all: Kombu deliberately has no Google Play Services and so no crash reporting. The maintainer wants a way to report bugs and wishes from inside the app, as GitHub issues in the project's repository, together with what the app knew at that moment.

## What Changes

- **A report function that the user turns on.** The account screen's section "App" gets a switch "Report bugs and wishes", off by default, in every build.
- **A report button over every screen.** While the reporter is on, a small, semi-transparent button sits at the right edge at half height over every screen of Kombu, including the editor, cooking mode and conflict screens. It opens the report sheet.
- **The report sheet:**
  - kind (bug or wish), title and description;
  - the app state and the error log, each with its own checkbox, on for bugs and off for wishes;
  - a full preview of exactly what will be sent, and a note that issues are public.
  - Nothing is sent before the user confirms.
- **The app state is a snapshot without personal data:**
  - app version, channel and build type; Android version, device model and app language;
  - the current area and screen;
  - whether an account is signed in;
  - the outcome of the last sync per area;
  - the number of pending changes and conflicts per area.
  - It never contains the server address, account names, or any recipe, item, chore, room or person name.
- **A small error log.** Kombu records the last 50 errors:
  - failed sync runs, with their kind and HTTP status;
  - caught exceptions at the places that already catch them;
  - crashes.
  - An entry holds the time, the area, the kind of error and the place in Kombu's own code, and never an exception message, URL or server response. That way the log carries no personal data by construction.
  - The log lives in a small file that survives a restart.
- **Crashes are offered for reporting.** When Kombu ended with a crash and the reporter is on, the next start asks whether to report it. The report sheet then opens with the crash in the log.
- **Signing in to GitHub, once.** Reports are sent as the user's own GitHub account. Kombu signs in with GitHub's device flow, the GitHub counterpart of the Nextcloud browser login:
  - Kombu shows a code, copies it, and opens github.com in the browser;
  - the user enters the code and allows Kombu;
  - the token is limited to creating issues in Kombu's repository.
  - The sign-in stays stored, encrypted, until the user signs out in the section "App".
- **Sending:**
  - Kombu creates the issue through GitHub's REST API and then shows its number with an action to open it in the browser, where the user can add a screenshot.
  - Without network, or when GitHub refuses, the draft is kept and nothing is lost (R2). Kombu never sends in the background.
- **Repository side:**
  - issue forms for bugs and wishes, with the same sections as a report from the app;
  - a workflow that labels app reports, because GitHub drops labels sent by users without push access.
- **Build configuration:** the target repository and the client ID of the GitHub App are Gradle properties, like the update repository. A build without them has no reporter, so forks never report to this repository.

### Out of scope

- screenshots in the report: GitHub's API cannot attach images to an issue;
- reporting without a GitHub account, by e-mail, or through a Nextcloud share;
- a relay server or a token built into the app (fixed decision: no own backend; anything in the APK is public);
- revoking the GitHub token on the server when signing out: that needs the app's client secret, which must not be in the APK. Kombu deletes the token and points to the GitHub page where the user revokes access;
- a general debug log or verbose logging: only errors are recorded;
- reading or commenting on existing issues, and searching for duplicates.

## Capabilities

### New Capabilities

- `bug-reporting`:
  - the switch in the section "App" and the report button;
  - the report sheet with kind, text, state, log and preview;
  - the app state snapshot and what it must never contain;
  - signing in to and out of GitHub;
  - sending, the result and keeping the draft;
  - the crash prompt at the next start;
  - the issue forms and the labelling workflow in the repository;
  - the build configuration without which there is no reporter.
- `error-log`:
  - which errors Kombu records;
  - what an entry contains and must never contain;
  - the size limit;
  - keeping the log across a restart and a crash;
  - recording crashes.

### Modified Capabilities

None. The section "App" of the account screen is still being specified by the active change `app-updates`. The switch and the GitHub sign-in are specified in `bug-reporting` and placed in that section, so `app-updates` stays as it is.

## Impact

- **New pure Kotlin module `github-client`** (no Android dependency, tested against MockWebServer):
  - device flow: request a code, poll for the token, refresh the token;
  - look up the repository ID;
  - create an issue.
  - It uses OkHttp and kotlinx.serialization, which the project already has.
- **New pure Kotlin module `bug-report`** (no Android dependency, unit-tested):
  - the report model and its rendering as an issue title and Markdown body;
  - the state snapshot model;
  - error log entries, reducing a stack trace to Kombu's own frames, the ring buffer and its file format.
- **`app`:**
  - the report button in the navigation host (`KombuApp`) and the report sheet;
  - the crash prompt;
  - the switch, GitHub sign-in and sign-out in the section "App";
  - the snapshot sources;
  - an uncaught-exception handler installed in `KombuApplication`;
  - preferences, and the encrypted token store with the existing key source;
  - the draft store;
  - string resources in `values/` and `values-de/`.
- **`sync`:** failed runs are recorded in the error log.
- **Build:** the Gradle properties `kombu.reportRepository` and `kombu.reportClientId` become build config fields, next to `kombu.updateRepository`.
- **Repository:**
  - `.github/ISSUE_TEMPLATE/bug.yml`, `feature.yml` and `config.yml`;
  - a workflow `.github/workflows/label-reports.yml` that uses only `GITHUB_TOKEN`.
- **One-time setup by the maintainer on github.com:**
  - create a GitHub App with the repository permission "Issues: read and write" and the device flow enabled;
  - install it on this repository only;
  - put its client ID into `gradle.properties`. The client ID is public and not a secret.
- **Dependencies:** none new. No Google Play Services.
- **Fixed decisions and rules relied on:**
  - no own backend: GitHub is the project's issue tracker, not a store for household data;
  - no Google Play Services;
  - R2: a draft is never lost;
  - R4: nothing personal in the repository, and nothing personal in a report unless the user writes it;
  - R5: all texts in resources, with one deliberate exception: the issue text itself is always English and made in code, because it is addressed to the project's tracker and not part of the UI (design D5).
- **Quality gates:** the new modules meet 90 % lines and 80 % branches. No gate is loosened.

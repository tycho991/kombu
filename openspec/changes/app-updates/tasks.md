# Tasks

## 0. Branches and the rule for agents

- [x] 0.1 Create the branch `dev` from `main`, push it, and commit this plan there. Add the rule for agents to AGENTS.md (design D8):
  - work only on `dev`;
  - dev tags only after green CI and a passed high-level code review, with the review summary in the annotated tag;
  - merge `dev` → `main` by pull request only at a dev-tagged commit with green CI;
  - stable tags after that merge, and never approve a stable run.

  Verify that `git branch -r` shows `origin/dev`, that CI runs green on `dev`, and that AGENTS.md states the rule.

## 1. Version and release key (build)

- [x] 1.1 Read the version from the Gradle property `kombu.version` in the application convention plugin (design D1).
  - Name and code come from `<major>.<minor>.<patch>` or `<major>.<minor>.<patch>-dev.<n>`, with code `(10000·major + 100·minor + patch)·100 + s` (s = n, or 99 for stable).
  - Without the property, the build uses `0.0.0-dev` and code 1.
  - A malformed value, or one below `0.1.0`, fails the build with the expected form.
  - Enable `buildConfig` for the app. Add `UPDATER` (true in release, false in debug) and `UPDATE_REPOSITORY`, from `kombu.updateRepository`, with the default `tycho991/kombu` in `gradle.properties`.

  Verify on the command line:
  - `./gradlew :app:assembleRelease -Pkombu.version=1.2.3` gives version name 1.2.3 and code 1020399, and `0.2.0-dev.3` gives code 20003 (`aapt2 dump badging`);
  - `-Pkombu.version=1.2`, `1.100.0`, `1.2.3-dev.0`, `1.2.3-dev.99` and `1.2.3-beta.1` fail;
  - `./gradlew build` is green.
- [x] 1.2 Document releases in the README, in the section "Signed release APK", and in CONTRIBUTING.md:
  - the two branches and the merge from `dev` to `main`;
  - stable and dev tags, who may push and merge what, and that only stable runs need the maintainer's approval;
  - the review before a dev tag;
  - creating the keystore once, and the backup outside the machine;
  - printing the certificate's SHA-256 fingerprint into `config/release-certificate.sha256`;
  - the environments `release` and `dev-release` with their four secrets each (`gh secret set --env`);
  - the GitHub settings of D8.

  Verify by reading. Keep the existing local `keystore.properties` path documented.

## 2. Release workflow (CI)

- [x] 2.1 Add `.github/workflows/release.yml` (design D2):
  - **Classification:** the tag pattern `v*.*.*`, the stable and dev forms, and the branch ancestry check (`main` or `dev`).
  - **Job `build`:** no secrets and `contents: read`. The pinned actions of `ci.yml` with the Gradle cache disabled, `build :app:assembleRelease -Pkombu.version`, the `aapt2` version check, and the unsigned APK uploaded as an artifact.
  - **Job `sign`:**
    - the environment `release` or `dev-release`, with no checkout;
    - `zipalign -P 16 -f 4` and `apksigner sign` from the pinned build tools of the runner image, with secrets only in environment variables, and `apksigner verify --print-certs` against `config/release-certificate.sha256` read through the API at the tag;
    - `gh release create`, with `--prerelease` and the tag annotation as notes for dev;
    - the keystore deleted in an `always()` step.

  Leave `ci.yml` untouched.

  Verify with `actionlint` if available, or a careful read, and by pushing the workflow to `dev`: CI stays green, and no release run starts without a tag. The real runs are tasks 7.2 and 7.4.
- [x] 2.2 With the maintainer's OK, set up the GitHub settings with `gh api` (design D8):
  - the ruleset for `main` (pull request and the check "Build and check" required, no force push, no deletion);
  - immutable releases;
  - the environments `release`, with the maintainer as required reviewer and tags `v*.*.*`, and `dev-release`, without a reviewer and with tags `v*.*.*-dev.*`.

  Verify by reading them back with `gh api`, including the rules in effect for `main` (`rules/branches/main`). A test push to `main` is left out on purpose: if a rule were wrong, it would change `main`.
  - Done on 2026-12-01: `release` (reviewer: the maintainer, tags `v*.*.*`), `dev-release` (tags `v*.*.*-dev.*`), immutable releases on, and on `main` the rules deletion, non_fast_forward, pull_request (merge commits only) and required_status_checks ("Build and check").

## 3. Release client (`release-client`, pure Kotlin)

- [x] 3.1 Create the module `release-client`, with the JVM library and serialization plugins, OkHttp and kotlinx.serialization. Register it in `settings.gradle.kts` and in the build-system check of pure modules.
  - Add `ReleaseVersion` with `parse`, comparison, `isStable` and `code`, all with KDoc.
  - Verify with `ReleaseVersionTest`:
    - valid and invalid stable and dev tags;
    - the ordering `0.1.0 < 0.2.0-dev.1 < 0.2.0-dev.2 < 0.2.0`;
    - codes for `0.1.0`, `0.2.0-dev.3`, `1.2.3` and `1.3.0`, the same examples as task 1.1. Also verify that the module boundary check accepts it.
- [x] 3.2 Add `ReleaseClient.latest(channel)` and `LatestRelease` (design D3), with KDoc. Verify with MockWebServer:
  - Stable: an available release with the APK asset and its digest, and a pre-release tag on `/releases/latest` rejected;
  - Dev: the release list with drafts and unparsable tags dropped, pre-releases included, and the highest version chosen, also when it is stable;
  - a 404;
  - a non-version tag;
  - a missing asset, or an asset without a digest;
  - 403 and 429 with rate-limit headers;
  - a 500;
  - a dropped connection;
  - the request headers: `Accept`, the API version and `User-Agent`, and no `Authorization`.
- [x] 3.3 Add `ReleaseClient.download()` with streaming SHA-256 and size checks, writing `.part` and then the target file, with KDoc. Verify with MockWebServer:
  - a matching body, including after a redirect;
  - a wrong digest;
  - a wrong size;
  - a truncated body;
  - no `.part` or target left behind on failure.

  Keep the module at 90 % lines and 80 % branches.

## 4. Updater in the app: preferences, scheduling, worker

- [x] 4.1 Add `UpdatePreferences` (DataStore `updates`) with `automatic`, `channel`, `ready`, `rejected` and `lastRunVersion`, and wire it in `AppContainer` (design D4). Verify with a Robolectric test of the defaults and persistence.
- [x] 4.2 Add `UpdateScheduler`, with the unique periodic work, start work and manual work, and their constraints. Start it from app start only when `BuildConfig.UPDATER` and `automatic` hold, and cancel it when automatic updates are turned off. Verify with `work-testing`:
  - the constraints (unmetered and battery not low, or connected for the manual work);
  - `KEEP`;
  - nothing scheduled when `UPDATER` is false or `automatic` is off.
- [x] 4.3 Add `UpdateWorker` (design D4, steps 1–4), with a fake `ReleaseClient` behind an interface. Verify with Robolectric:
  - newer, same and older versions, on both channels;
  - Dev back to Stable waiting while the installed dev version is newer;
  - a rejected version on an automatic run and on a manual run;
  - an existing ready file reused;
  - older files deleted;
  - a mismatch with no retry and no notification;
  - silence on automatic failures;
  - the manual outcome data (up to date, ready, failed with a reason).

## 5. Installing

- [x] 5.1 Add `AppUse` (activity counter in `KombuApplication` plus `CookingTimers.timers`), and `installWhenIdle` with the delayed, cancellable install work (design D5). Verify with Robolectric and `work-testing`:
  - the install is deferred while an activity is started, and while a running or paused timer exists;
  - it is enqueued 1 minute after the last activity stops, and cancelled when an activity starts again.
- [x] 5.2 Add `UpdateInstaller.install()` with `PackageInstaller`:
  - the session parameters per API level;
  - the check of `canRequestPackageInstalls`;
  - the `release` manifest with `REQUEST_INSTALL_PACKAGES` and `UPDATE_PACKAGES_WITHOUT_USER_ACTION`.

  Verify:
  - with `ShadowPackageInstaller`: session created, written and committed, with `requireUserAction` set to "not required". Robolectric runs offline only on API 36 and 37, so the paths for API 29 and 31 are checked on devices in 7.4 and 7.5. Update ownership is not requested (design D5);
  - the "not allowed" notification when installs are not permitted;
  - the debug manifest has neither permission (Robolectric test), and the release APK has both (`aapt2 dump permissions`, since there are no release unit tests).
- [x] 5.3 Add `InstallResultReceiver` and the notification channel `updates` with English and German names, plus the notification texts in English and German. Verify with Robolectric for each status:
  - pending user action: a notification whose content intent is the supplied `EXTRA_INTENT`, and `ready` kept;
  - success: `ready` cleared and the file deleted;
  - incompatible, conflict or invalid: the version rejected and the file deleted;
  - aborted: `ready` kept.

  Keep the app at 70 % coverage.

## 6. After an update and the account screen

- [x] 6.1 Show the message after an update from `MainViewModel`, comparing with `lastRunVersion` and cleaning up stale ready files (design D6), with the string in English and German. Verify with a Robolectric UI test:
  - shown once after a version change;
  - not on a first install;
  - not on the next start.
- [x] 6.2 Add the section "App" to the account screen: the version, the channel with its waiting hint, the switch, "Check for updates" with its outcomes, a ready update with "Install now", and the "not allowed" hint with "Allow". In debug builds it shows only the version. All strings are in English and German. Verify with Robolectric UI tests in English and German:
  - choosing Dev or Stable is stored and used at the next check, and the waiting hint appears;
  - the switch cancels and schedules the work;
  - each outcome text;
  - "Install now" calls the installer without the in-use check;
  - "Allow" opens the settings intent;
  - a debug build shows the version only.
- [x] 6.3 Update the README: automatic updates, the two channels, what Kombu sends to GitHub (an unauthenticated request for the latest release, and the APK download), the switch, and the first install from the release page. Verify that `./gradlew build` is green and CI is green.

## 7. First distribution (with the user)

- [x] 7.1 The maintainer creates the release keystore and its backup, and sets the four secrets in both environments. The fingerprint is committed to `config/release-certificate.sha256` on `dev`. The commands are prepared for the maintainer; the key and its passwords never leave the maintainer's machine except as encrypted secrets. Verify that the fingerprint file is committed and both environments list four secrets.
- [x] 7.2 After a passed high-level review, publish `v0.1.0-dev.1` from `dev`. Then open and merge the pull request `dev` → `main` at that commit, and push the tag `v0.1.0` on `main`. The maintainer approves the stable run. Verify:
  - the dev run published a pre-release without an approval;
  - the run waited for the approval;
  - the release `v0.1.0` has `kombu-0.1.0.apk` with a digest;
  - `apksigner verify --print-certs` on the downloaded APK shows the committed fingerprint;
  - the log of the `build` job has no access to secrets, and no log shows a secret.
  - Done on 2026-12-02. `v0.1.0-dev.1` failed to sign until the secrets were corrected, and the certificate check needed a fix for the output of apksigner 37, so the dev releases went on to `v0.1.0-dev.2` and `v0.1.0-dev.3`. Pull request #1 merged `dev` into `main` at `v0.1.0-dev.3` (6a82cb3) with the merge commit f77a08e, which carries `v0.1.0`. Results: the dev runs of `dev.2` and `dev.3` published pre-releases without an approval; the stable run waited for the maintainer's approval; `v0.1.0` is the latest release, not a pre-release, with `kombu-0.1.0.apk` and its SHA-256 digest, which matches the download; apksigner shows one v3 signer with the committed fingerprint, and the APK has versionCode 10099; the `build` job runs without an environment and sees only the GitHub token, and the signing job's log shows the secrets only masked.
- [ ] 7.3 Install `v0.1.0` from the release page on the maintainer's phone, next to the debug build, and on the second household member's phone. Sign in to each person's own account and allow installing apps. The maintainer's phone switches to Dev. Verify that both phones show version 0.1.0 and their channel on the account screen, and see the shared shopping list. This also covers the deferred test of the release APK with the real key.
- [ ] 7.4 After a passed high-level review, publish `v0.2.0-dev.1` and then `v0.2.0-dev.2` from `dev`. Verify:
  - both are pre-releases, published without an approval;
  - the second phone (Stable) ignores them;
  - on the Dev phone, `dev.1` arrives as "ready, tap to install" and installs after the confirmation;
  - `dev.2` installs on Android 12+ without a confirmation, only after the app was left;
  - an open app or an existing cooking timer holds the install back;
  - the message after an update appears once;
  - local unsynced changes survive;
  - while Android's confirmation is open, Kombu's screen only pauses, and no second install attempt starts (review of 0.1.0-dev.1);
  - after dismissing the confirmation notification, "Install now" opens the kept confirmation again, and the next check brings the notification back (review of 0.1.0-dev.1).
  - Progress on 2026-12-02: `v0.2.0-dev.1` (bd0321c) and `v0.2.0-dev.2` (cc9470a) are pre-releases, published without an approval, with versionCodes 20001 and 20002, the committed certificate and matching digests; the latest release stays `v0.1.0`. `dev.1` installed on the Dev phone after the confirmation. `dev.2` installed without a confirmation from Android, but Google Play Protect, which rates the APK as harmful, interrupted it with its own warning. Kombu cannot prevent that warning; the README says it may also appear on updates. Still open: the Stable phone, the hold-back by an open app or a cooking timer, the message once, unsynced changes, and the two confirmation checks.
  - Progress on 2026-12-04: `v0.2.0-dev.6` reached the Dev phone, which ran `dev.5` installed by hand, and Kombu installed it after the maintainer tapped the "ready" notification; Kombu is now the installer of record, so the next update should install without a confirmation. The message after the update was not seen, but it may have slipped by: it was a short snackbar, partly covered by the start screen. It now stays long and has an "OK" (`UpdateMessageTest`); check it again at the next update.
  - Progress on 2026-12-05: `v0.2.0-dev.9` reached the Dev phone and Kombu installed it in the background while another app was in front, without a confirmation from Android; Google Play Protect showed its own warning again, which the maintainer dismissed. The message "Kombu was updated to 0.2.0-dev.9." (in German on the phone) appeared at the next start with its "OK" and not again after a restart; the lists and the plan were all there. It covered the recipe search, fixed in the next dev release. Still open: the Stable phone, the hold-back by an open app or a cooking timer, unsynced changes, and the two confirmation checks.
  - Progress on 2026-12-13: `v0.2.0-dev.24` against `dev.23` on the Dev phone (Android 17, Kombu the installer of record). "Check for updates" with Kombu in front said "Version 0.2.0-dev.24 is ready" and installed nothing for over a minute while Kombu stayed in front. With a cooking timer running, the install worker ran one minute after leaving the app and only planned a retry; no install started, twice. After the timer was cancelled, leaving the app started the install one minute later. Google Play Protect now blocks the install ("harmful app blocked", only "OK" and "More details") instead of only warning as before, so `dev.24` did not install and the phone stays on `dev.23`. Found: after a block, Kombu starts a new attempt each time the app is left, one minute later, and every 15 minutes while it is in use, so Play Protect's dialog comes back over other apps; to be fixed in its own change. Still open: the Stable phone, unsynced changes, the message once after an update (no update installed), and the two confirmation checks (planned on an Android 10 emulator).
  - Decision on 2026-12-13: the maintainer dropped the two confirmation checks on Android 10, as that version is too old to be worth a device run. Android 12+ with Kombu as the installer of record shows no confirmation, so these checks stay covered by unit tests only.

- [ ] 7.5 Run the deferred checks before the first distribution:
  - the open points of `nextcloud-login` 6.2: the browser login, the app password "Kombu" in the security settings, staying signed in after an offline restart, logout removing the app password, and the errors for a wrong address and for an address without Cookbook, in English and German;
  - the open points of `recipe-sync` 7.2: a recipe edited in the web interface arrives on the next sync, flight mode shows the offline problem, and revoking the app password shows "sign in again" while re-login keeps the recipes;
  - `recipe-sync` 2.4: the excluded-field list confirmed against the household server, with anonymised fixtures (R4);
  - a test of the main flows on Android 10, on a device or an emulator.

  Verify by noting the results without server details in this task and in the status doc, and fix or file anything found.

  - Progress on 2026-12-03 (Pixel 8, Android 16, debug build next to the release, against the household server):
    - Login through the browser worked, and the security settings listed the new app password as "Kombu". The first sync filled the recipe list.
    - The address errors, in English and German: `example.com` reports that no Nextcloud was found, an unresolvable host that the server cannot be reached, and `http://…` asks for HTTPS.
    - Logout showed the confirmation with the right text, returned to the login screen, and removed the app password from the security settings.
    - Still open: a restart offline, the error for an address without Cookbook (no such account at hand; covered by unit tests), all of `recipe-sync` 7.2 (a web edit arriving, flight mode, a revoked app password), `recipe-sync` 2.4, and the main flows on Android 10 (the start screen there passed the app-icon check, the flows after login were not tried).

## Workflow follow-up

- After the next stable release, approved by the maintainer, confirm the Stable update path on the second phone.
- Archive `app-updates` after the user's approval, syncing the new spec `app-updates` and the deltas of `build-system` and `continuous-integration`.
- Update the status doc.

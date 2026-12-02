# Design

## Context

See proposal.md for the motivation. What exists today:

- **Build:**
  - `AndroidApplicationConventionPlugin` sets `versionCode = 1` and `versionName = "0.1.0"`. Debug builds get the application ID suffix `.debug` and the name "Kombu Debug".
  - `ReleaseSigning.kt` signs the release variant when a git-ignored `keystore.properties` names a keystore. Without it, the APK stays unsigned, with a warning.
  - The dependency metadata block is already left out of the APK.
  - `buildConfig` is not enabled yet.
- **CI:** one workflow, `ci.yml`, runs `./gradlew build --continue` on every push and pull request. It uses read-only permissions, no secrets, and actions pinned to commit SHAs.
- **App:**
  - `AppContainer` builds one shared `OkHttpClient`, the DataStores (shopping, browse, timers, account) and the `SyncScheduler` on WorkManager.
  - `AndroidTimerSystem` owns the timer notification channels. `CookingTimers.timers` is a flow of the timers that exist: running, paused or ringing.
  - `MainActivity` is the only activity. The account screen shows the server and the login name, and offers to sign out.
- **Data:** Room has an exported schema and migrations 1→4. Local data therefore already survives an app update, as long as every later schema change comes with a migration, which the project already requires.
- **Pure modules:** `nextcloud-auth` and `cookbook-client` use OkHttp and kotlinx.serialization, and test against MockWebServer.

## Goals / Non-Goals

**Goals:**
- The only trust anchors are the release certificate and GitHub's TLS. Android refuses an update signed by another key. The SHA-256 digest from the release protects against truncated or corrupted downloads.
- The release key is only available to a signing step that runs no project code, and only for release tags on the right branch.
- Stable releases need the maintainer's explicit approval; dev releases can be published by an agent following the documented rule.
- The update logic that does not need Android lives in a pure module with full tests.
- Nothing in the update path can lose local data or interrupt someone using the app.

**Non-Goals:**
- No update server or file of the project's own. GitHub's REST API and release assets are used as they are.
- No delta updates, no release notes in the app, no channels beyond Stable and Dev.

## Decisions

### D1 Version from a Gradle property

- The application plugin reads the Gradle property `kombu.version`. When it is set, it must be either:
  - `<major>.<minor>.<patch>` (stable), or
  - `<major>.<minor>.<patch>-dev.<n>` (dev).

  Digits only, minor and patch 0–99, n 1–98 (99 is taken by the stable version), and at least `0.1.0`. Anything else fails the build with the expected forms.
- The version name is the value.
- The version code is `(10000·major + 100·minor + patch)·100 + s`, where s is n for a dev version and 99 for a stable one. So `0.1.0` is 10099, `0.2.0-dev.3` is 20003, and `0.2.0` is 20099. Every dev version of a number sits below its stable version and above the previous stable version. The largest code stays far below Android's limit of 2,100,000,000 for any realistic major version.
- Without the property, the build uses the version name `0.0.0-dev` and the version code 1. That is older than every release, so a local release build gets replaced by the first real release.
- The release workflow passes the tag without its `v`.
- Dev versions count up toward the next stable version. After `v0.1.0`, dev releases are `v0.2.0-dev.1`, `.2` and so on, unless the next stable release is planned as a patch (`v0.1.1-dev.1`).

*Alternatives:*
- A version file in the repository, bumped by a commit. Rejected: it would duplicate the tag and could disagree with it.
- Deriving the version from `git describe`. Rejected: it adds a dependence on git history at configuration time and makes builds from source archives fail.
- Dev versions after the stable one (`0.1.0-dev.3` meaning "after 0.1.0"). Rejected: semantic versioning orders pre-releases before their version, and GitHub and every tool read it that way.

### D2 Release workflow `release.yml`

**Trigger and kinds**
- The workflow runs on `push: tags: ['v*.*.*']`. A first step classifies the tag:
  - stable: `v<major>.<minor>.<patch>`, which must be on `main`;
  - dev: `v<major>.<minor>.<patch>-dev.<n>`, which must be on `dev`.
- It checks this with `git merge-base --is-ancestor "$GITHUB_SHA" origin/<branch>` after a full-history checkout.
- Anything else fails the run.

**Job `build` (no secrets, `permissions: contents: read`)**
- It uses the same pinned actions as `ci.yml`: wrapper validation, Temurin 21, and setup-gradle with the cache disabled. No release run reads a cache that another run wrote.
- `./gradlew build :app:assembleRelease -Pkombu.version=<version>` runs all checks again and produces the unsigned release APK. Without `keystore.properties`, the build signs nothing, as specified.
- It checks with `aapt2 dump badging` that the version name equals the tag.
- It uploads the unsigned APK as a workflow artifact.

**Job `sign` (`needs: build`)**
- It runs in the environment `release` for stable tags or `dev-release` for dev tags, with `permissions: contents: write`.
- It does not check out or run project code. It only:
  - downloads the artifact;
  - decodes the secret `RELEASE_KEYSTORE` (base64) into `$RUNNER_TEMP`;
  - runs `zipalign -P 16 -f 4` (4-byte alignment, 16 KB pages) and `apksigner sign`, with `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` passed through environment variables, never on the command line. These and `apksigner verify` below come from the Android build-tools pinned in the workflow (`BUILD_TOOLS`), which must ship with the runner image: no tools are downloaded in this job, and a release fails when the image lacks that version. The step that checks for the pinned build tools is the same in both jobs, so it also requires `aapt2`, which only the build job uses;
  - runs `apksigner verify --print-certs`; its SHA-256 certificate digests, matched whatever prefix the version of apksigner puts before them, must be exactly one and equal `config/release-certificate.sha256`. The output goes to the log, so a failure shows its reason. The job reads that one file through the GitHub API at the tag, not through a checkout.
- It then publishes `kombu-<version>.apk`:
  - stable: `gh release create "$TAG" … --verify-tag --title "Kombu <version>" --generate-notes`;
  - dev: the same with `--prerelease`, and the notes taken from the tag's annotation, which holds the review summary (D8).
- GitHub computes and publishes the asset's SHA-256 digest.
- A final `if: always()` step deletes the keystore file.

**Environments**
- `release`:
  - The maintainer is a required reviewer, so the `sign` job waits until the maintainer approves it in GitHub, which also works from the GitHub mobile app.
  - Its deployment rule admits only tags matching `v*.*.*`.
  - The job checks the stable form again, because GitHub's tag patterns cannot exclude `-dev`.
- `dev-release`: it has no reviewer, and its deployment rule admits only tags matching `v*.*.*-dev.*`.
- Both hold the same four secrets, because both channels must be signed with the same key for one app.

**Unchanged:** `ci.yml` stays as it is. It also runs for the tag push, without secrets.

*Alternatives:*
- Signing inside the Gradle build with `keystore.properties`, as for local builds. Rejected for CI: build scripts, plugins and test code would run with the key on disk, so a compromised dependency or a careless change on `dev` could read it.
- Running the signing workflow from `main` through `workflow_run`. This would also keep the workflow file out of reach of `dev`. Rejected for now: the boundary to agents is a rule, not a separate identity, so the extra indirection buys little. It can be adopted later without changing the specs.
- A third-party release action. Rejected: `gh` is preinstalled on the runners and needs no further pinned dependency.

### D3 Pure module `release-client`

This is a new JVM library with `kombu.jvm.library` and serialization. It depends on OkHttp and kotlinx.serialization, has no Android dependency, and is added to the build-system list of pure modules.

**`ReleaseVersion`**
- A comparable value of major, minor, patch and an optional dev number. It is ordered as in D1, so dev versions come before their stable version.
- `parse("v1.2.3" | "1.2.3" | "v1.2.3-dev.4" | …)` gives `null` for anything else.
- `isStable` is true without a dev number.
- `code` follows D1. The build logic has its own small copy of the formula, because build-logic cannot depend on project modules. A test pins both to the same examples.

**`ReleaseClient(http, repository, apiBase = https://api.github.com/)`**

`latest(channel)`:
- **Stable:** requests `GET /repos/{repository}/releases/latest`. That endpoint never returns drafts or pre-releases. Its tag must parse as a stable version.
- **Dev:** requests `GET /repos/{repository}/releases?per_page=30`, drops drafts and tags that do not parse, and takes the highest version, stable or dev. Thirty releases cover far more than the gap between two stable releases.
- Both send `Accept: application/vnd.github+json`, `X-GitHub-Api-Version` and a `User-Agent` of `Kombu`, and no credentials or account data.
- It returns a sealed `LatestRelease`:
  - `Available(version, apk)`, where `apk` is the asset named `kombu-<version>.apk` with its download URL, size and SHA-256 from the asset's `digest` field (`sha256:<hex>`);
  - `NoRelease`: a 404, no parsable tag, or no such asset or no digest;
  - `Failed(reason)`: network, limited (403/429 with rate-limit headers), or server.

`download(apk, target: File)`:
- Streams the body to `target.part` while computing the SHA-256 digest. OkHttp follows the redirect to GitHub's storage.
- It checks the size and the digest, then moves the file to `target`.
- It returns `Downloaded`, `Mismatch` or `Failed`. Partial files are always deleted.

The repository comes from the app: `BuildConfig.UPDATE_REPOSITORY`, from the Gradle property `kombu.updateRepository` with the default `tycho991/kombu` in `gradle.properties`. A fork overrides it without touching code.

*Alternatives:*
- Our own `.sha256` asset. Rejected: GitHub publishes the digest of every asset, and a second file could disagree with it.
- Reading the release page as HTML. Rejected: the REST API is stable and documented.

### D4 Updater in the app: preferences, scheduling, worker

**Package `update/` in `app`**

It is active only when `BuildConfig.UPDATER` is true: release yes, debug no. With the flag off, nothing is scheduled and the account screen shows only the version and never asks Android whether Kombu may install apps: without the permission in the manifest, Android throws.

**`UpdatePreferences` (a new DataStore `updates`)**

It holds:
- `automatic` (default true);
- `channel` (Stable or Dev, default Stable);
- the `ready` update: version, file and digest;
- a `rejected` version, which Android refused to install, for example because of a wrong key;
- `lastRunVersion`, for the message after an update.

**`UpdateScheduler`**
- **Unique periodic work `app-update`:** every 12 hours, with the constraints unmetered network and battery not low. It is enqueued with `KEEP` at app start when `automatic` is on, and cancelled when it is turned off.
- **One-time work `app-update-start`:** at app start, with the same constraints, `KEEP`.
- **One-time work `app-update-manual`:** for "Check for updates", without a network constraint, so mobile data is allowed and a missing network fails at once with "No network" instead of waiting. The UI follows the `WorkInfo` of the request made since the app started, so a result kept by WorkManager from an earlier run is not shown again (a check of an earlier run that still runs shows as running; a new request shows as running until WorkManager lists it, and as idle once it is listed no more, so the button never sticks), and reads the outcome from the output data: up to date, ready <version>, or failed <reason>.
- **Two locks:** the periodic, the start and the manual check may overlap, for example on the first start. A check mutex runs them one after another, so they never write the same download; it may be held across network calls and the download. Every change of `ready` (by a check, the installer, an install result, a cleanup or the channel switch) takes a second, short mutex, owned by `UpdateCheck` and shared with `UpdateInstaller`, `InstallResults` and `AppUpdates`. It is never held across a network call, so the result receiver and the account screen never wait for a download. A check stores a download only after reading the channel again under that lock: a dev version downloaded while the user chose Stable is deleted, and the check looks again on Stable. Whenever a ready update is dropped or replaced, its notification is removed and Kombu's sessions that wait for a confirmation are abandoned first, then `ready` is forgotten, then the file is deleted; this runs non-cancellable, so a stopped check or a closed screen cannot leave a dropped update confirmable or an entry without a file.

**`UpdateWorker`**
1. Ask `ReleaseClient.latest(channel)`. When there is no usable release, for example while the APK of a new release is still being uploaded (on Dev: the newest release has no APK yet), a ready update is kept if its file exists and it is newer than the running version. Releases are immutable, so a broken release is fixed by a newer one, not by deleting it. When the release's code is not higher than `BuildConfig.VERSION_CODE` (so switching from Dev back to Stable simply waits), or it is the rejected version (except on a manual check), delete any stale ready file and stop.
2. When this version is already ready and its file exists, go to step 4.
3. Download it into `noBackupFilesDir/updates/kombu-<version>.apk`. Delete older files there. On a mismatch or failure, return success without retry: the next periodic run tries again, so a bad download does not loop. Store `ready`.
4. Hand the update to the installer (D5), also after a manual check, so that a confirmation Android needs is offered by notification once the user has left the app. The installer does nothing on its own while automatic updates are off; turning them off also cancels pending install attempts.

Automatic runs never post a notification for a network or server failure (spec "Permission to install"). Only the manual check reports the reason.

### D5 Installing: `UpdateInstaller` and `InstallResultReceiver`

**`AppUse`**
- It counts the started activities through `ActivityLifecycleCallbacks` in `KombuApplication`, and reads whether `CookingTimers.timers` is non-empty.
- In use means an activity is started or a timer exists. Paused timers count too, because the user is still cooking.
- This needs no new dependency. `lifecycle-process` would also work, but the counter is a few lines and testable.

**`installWhenIdle()`**
- When the app is in use, it enqueues one-time work `app-update-retry` with a delay of 15 minutes (`REPLACE`). Coming back to the app does not cancel it. When the user left the app less than a minute before an attempt, the attempt waits as after leaving (`app-update-install`, 1 minute), so a short switch to another app never installs; the retry is enqueued again as well, because coming back cancels the attempt after leaving.
- When the last activity stops, `AppUse` enqueues one-time work `app-update-install` with a delay of 1 minute, so that a short switch to another app does not install. When an activity starts again, this work is cancelled, also when the screen came back while it was being enqueued. This happens only when Android installs without asking (Android 12+, Kombu is the installer of record, read from `getInstallSourceInfo`): otherwise each leave would bring a notification, and the checks offer the update instead.
- The install work checks again whether the app is in use, and then calls `install()`.

**`install()`**
0. A ready update that is gone, whose code is not higher than the installed one, or that is a dev version while Stable is chosen, is dropped and withdrawn, and nothing is installed. This covers an update whose success was never reported.
1. When `packageManager.canRequestPackageInstalls()` is false, post the update notification with the text "not allowed". Its action opens `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` for Kombu. The account screen shows the same. Stop.
2. Open a `PackageInstaller` session (`MODE_FULL_INSTALL`, `setAppPackageName`). On API 31+ it uses `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`. Update ownership (API 34+) is not requested: it would need the extra permission `ENFORCE_UPDATE_OWNERSHIP`, and being the installer of record already lets Kombu update itself without a confirmation.
3. Under the short lock, look at Kombu's latest session first. While it waits for a confirmation Android asked for (the confirmation is kept as an intent URI with its session id and version, and reused only for that version and for one day; after that a fresh session is made, in case the kept one is stuck after the user approved it), no new session is made: "Install now" opens that confirmation, and a background attempt posts its notification again, which alerts only if the user had dismissed it. While it is committed and under way without a confirmation, for example installing, every attempt waits for up to 30 minutes, so the same APK is never installed twice; "Install now" then says that the update is being installed. A session's age is measured in time since boot when no restart lies in between (told by Android's boot count), else by the wall clock, but after a restart at least the time since this boot. When the clock went back, the age is the time that surely passed: since the session if it may be the same boot, else since this boot. So a clock set back never ends a waiting confirmation early, and a stuck session is still replaced once that much time really passed. With a readable boot count, a change of the clock within a boot changes no age; without one, a clock set forward ages a session as the wall clock says. A session that was never committed, for example because the process died while copying, is replaced, and so is a committed one whose confirmation got lost after those 30 minutes. Any result other than "needs confirmation" ends the wait for the kept confirmation. When a check finds a dev release after the user chose Stable, it neither keeps nor downloads it, drops only a ready dev update, and looks again on Stable. Leaving the app starts an install only if automatic updates are on, Kombu may install apps (so the "not allowed" notification does not return on each leave), and no confirmation of the ready version waits in a committed session. Otherwise abandon leftover sessions, create the session, remember its id, write the APK and commit with a `PendingIntent` to `InstallResultReceiver`. So a confirmation the user has open is never ended, a failed attempt loses no confirmation, and sessions never pile up. Holding the lock means that no drop of the update can withdraw in between and miss the new session; it covers binder calls and the local copy of the APK, no network. The intent carries the version, with one request code per version, and whether the user started the install. Results of another version than the ready one, or of another session than the latest, are ignored, so a late result of an older session changes nothing.
4. The manifest of the `release` source set adds `REQUEST_INSTALL_PACKAGES` and `UPDATE_PACKAGES_WITHOUT_USER_ACTION`. Debug builds do not request them.

**`InstallResultReceiver`**
- `STATUS_PENDING_USER_ACTION`: Android needs a confirmation (Android 10/11, or Kombu is not yet the installer of record). Post the update notification "ready, tap to install" with the `EXTRA_INTENT` that Android supplied. When the user started the install with "Install now" and a screen of Kombu is shown, also start that intent at once: this works without the notification permission. A background attempt never opens it over the app. The notification is posted all the same, as a fallback, because Android may drop an activity start without an error. A receiver for `MY_PACKAGE_REPLACED` removes it after the update, because the install kills the process before `STATUS_SUCCESS` arrives and Android keeps notifications across an update; it stays when the ready update is still newer, for example after an older version was installed by hand. The confirmation notification is not cancelled on a tap, so it stays a way back to the confirmation until the install ends. A damaged DataStore file starts over with automatic updates off (the state is a cache the next check rebuilds, and the user's switch cannot be read, so "on" must not stand in for it), and a read error is retried a few times and then thrown, so a read under the lock never hangs; the switch for automatic updates and the account screen keep observing after an error. No defaults are emitted meanwhile, so "off" never turns into "on". A download for which the phone has no room fails as a storage error, not as a missing network. A background attempt reads all its conditions under the lock (an update is ready, automatic updates are on, the app is not in use, the user did not just leave), because the user may change them while it waits. Results arrive in any order, so a "needs confirmation" for a session that no longer exists is ignored. A confirmation is stored before it is shown; when it cannot be stored, or the result cannot be read, its session is abandoned and nothing is shown, so it does not count as installing and the next attempt starts over. An attempt that makes a new session also removes the old notification. "Just left" is measured in time since boot, so a change of the clock cannot hold installs back. A manual request that WorkManager has not listed shows as running for 10 seconds at most. A write error is caught wherever the updater runs on its own (start, leaving the app, workers, receivers, the account screen), so it cannot crash the app; the next run tries again. The ready update stays.
- `STATUS_SUCCESS`: the process is usually killed before this arrives. When it does arrive, it clears `ready` and deletes the file.
- `STATUS_FAILURE_INCOMPATIBLE`, `_CONFLICT` and `_INVALID`: delete the file, clear `ready`, and store the version as `rejected`, so automatic runs do not download it again every 12 hours. A newer release or a manual check tries again; storing the retried version as ready lifts the rejection, so the next automatic check keeps it.
- Other failures (`_ABORTED`, `_STORAGE`, `_BLOCKED`): keep `ready`, and remove the notification, which would only open the ended session. The next periodic run or start tries again. When the user dismisses the confirmation, the result is `_ABORTED`, and the update is offered again (spec "Confirmation dismissed").
- After the first confirmed self-update, Kombu is the installer of record. From then on, Android 12+ installs without asking, as the spec says.

**Switching to Stable**

The channel is stored at once and a ready dev update is then dropped under the short lock, both in one non-cancellable context, so leaving the screen cannot store Stable but keep the dev update. Its notification is removed, Kombu's sessions that wait for a confirmation are abandoned, and a pending install attempt is cancelled, so confirming later does not install it anyway.

**Install at once**

The account screen's "Install now" calls `install()` directly, without the in-use check, because the user asked for it.

**Notification channel `updates`**
- It has default importance and an English/German name.
- One notification ID is used for "ready, tap to install" and for "not allowed". It is removed once the install succeeds or the update is replaced.
- Without the notification permission, the account screen still shows a ready update and its state.

### D6 After an update and the account screen

**At start**
- `MainViewModel` compares `BuildConfig.VERSION_NAME` with `lastRunVersion`.
- When the stored value exists and differs, it shows a snackbar "Kombu was updated to <version>".
- Then it stores the current version. On a first install, the value is only stored, without a message.
- It also cleans up a ready file whose version is not newer than the running one. The updater does the same when the app starts, also while nobody is signed in.

**Account screen section "App"**
- The version name.
- In release builds:
  - the channel, as two choices "Stable" and "Dev" with a short explanation. When the installed version is newer than the latest stable release and Stable is chosen, a hint says that Kombu waits for the next stable release;
  - the switch "Automatic updates";
  - "Check for updates", with the outcome text from D4;
  - when an update is ready: "Version <v> is ready" and "Install now";
  - when installing is not allowed: the hint and "Allow".
- All texts come from string resources in English and German.

### D7 Offline behaviour and failure modes

- **Offline:** automatic checks need an unmetered network, and WorkManager runs them only then. Nothing is shown. A manual check without network says "No network".
- **Rate limit:** unauthenticated, GitHub allows 60 requests an hour per IP, and Kombu makes about two a day per phone. A refusal counts as `Failed(limited)` and stays silent on automatic runs.
- **No release yet:** a 404 counts as up to date.
- **Corrupted download:** the digest mismatch deletes the file. The next run downloads again.
- **Wrong key:** Android refuses the install, and the version is rejected (D5). The workflow's certificate check (D2) makes this unlikely.
- **Disk full:** the download fails and is deleted. The next run tries again.
- **Process killed during the install:** this is expected. Android finishes the install and restarts nothing. The user opens Kombu, sees the message, and WorkManager's periodic work continues.
- **Local data:** the database, DataStores and the encrypted account stay in place, because an update keeps the app's data. Changes not yet uploaded are uploaded at the next sync.

### D8 Branches, the rule for agents, and GitHub settings

**Branches**
- Development happens on `dev`, which is created from `main` when this change starts. `main` changes only by a pull request from `dev`, merged with a merge commit, so the two branches never diverge. CI runs on both and on the pull request.
- The maintainer approves neither commits nor merges, only stable release runs.

**The rule**

It goes into AGENTS.md and the release section of CONTRIBUTING.md:
- AI agents commit and push only to `dev`, without approval.
- They may merge a pull request `dev` → `main` with green CI, but only at a commit that carries a dev tag, so that everything on `main` passed the review below.
- They may push a stable tag on `main` after that merge. They never approve a run in the environment `release`, so publishing waits for the maintainer.
- They may push a dev tag only after three things:
  - CI is green on the commit;
  - a code review at level high covers everything since the previous dev tag;
  - every important finding is fixed or rejected with a reason.
- The annotated dev tag's message summarizes the review, with its level, its findings and what became of them. It becomes the pre-release's notes.

**Enforcement**

GitHub cannot tell an agent from the maintainer, because agents act with the maintainer's access (the maintainer's choice). The settings below protect against accidents and against code on `dev`, not against an agent that breaks the rule. The status doc and the release notes make every release traceable.

**GitHub settings**

They are set up with `gh api` after the maintainer's OK, and listed in CONTRIBUTING.md so they can be checked:
- **A ruleset for `main`:** pull request required, the CI check "Build and check" required, no force push, no deletion.
- **Immutable releases on:** a published release's assets and tag cannot be changed, so a release once installed cannot be swapped.
- **The environments `release` and `dev-release`,** as in D2. Their secrets are set by the maintainer with `gh secret set --env`.

*Alternatives:*
- A separate GitHub App or machine account for agents, which rulesets could really restrict. It was offered and declined. It can be added later without changing the workflow or the specs.
- Only one branch, with dev releases tagged on `main`. Rejected by the maintainer: `main` should hold only reviewed states, the candidates for stable releases.

## Risks / Trade-offs

- **[Key loss]** Without the key, no installed copy can be updated, and every phone would need to uninstall, which loses local data. → The keystore is created once, with a backup kept outside the developer machine, and the README says so (task 1).
- **[Secret exposure in CI]** → The key lives only in environment secrets limited to release tags. It is used only in the `sign` job, which runs no project code, with pinned actions and the runner image's copy of the pinned build-tools version, and the keystore is deleted at the end. The workflow file itself sits on `dev` for dev tags, so a change to it could still reach the key; the rule and the review cover that, as decided. A compromised maintainer account could still publish. That is accepted for a household app and is the same trust as for the code itself.
- **[The rule is only a rule]** → It is written down in AGENTS.md, CONTRIBUTING.md and the agent's memory. Every release is traceable through its tag, its run and the status doc. A separate agent identity remains possible later (D8).
- **[A dev release breaks the app on the Dev phone]** → Only the maintainer's phone follows Dev. A fix ships as the next dev release. A schema migration released on `dev` is treated as final, so that a later stable release continues from it rather than from a different migration with the same number.
- **[GitHub changes the API or drops `digest`]** → A release without a digest counts as no update, so Kombu fails closed. The manual check shows "No update found", and a client fix is published by hand.
- **[First self-update needs a confirmation]** → This is expected. The notification leads to it, and later updates are silent on Android 12+.
- **[Install permission revoked by the user]** → It is shown on the account screen and in the notification, with a way to the setting.
- **[An update lands mid-use]** → The in-use check, the delay after leaving the app, and timers blocking installs keep this away. "Install now" is the user's own choice.
- **[Store builds later]** → The updater sits behind `BuildConfig.UPDATER` and the `release` manifest, so a store variant can drop it without touching its logic.

## Migration Plan

1. Create `dev` from `main` and commit this plan there. From then on, agents work on `dev`.
2. Implement on `dev` with CI green.
3. With the maintainer's OK, set up the GitHub settings (D8).
4. The maintainer:
   - creates the keystore with `keytool` and keeps a backup;
   - commits nothing secret;
   - provides the certificate fingerprint, which is committed to `config/release-certificate.sha256` on `dev`;
   - sets the four secrets in both environments.
5. Publish the reviewed state as the first dev release `v0.1.0-dev.1`. It is signed and published, but no phone follows it yet, which tests the dev path of the workflow.
6. Open and merge the pull request `dev` → `main` at that commit. Push the tag `v0.1.0` on `main`. The maintainer approves the run, and the release publishes `kombu-0.1.0.apk`.
7. On both phones:
   - download the APK from the release page and install it next to the debug build. Changes not yet uploaded in the debug build should be synced first;
   - sign in;
   - allow Kombu to install apps.

   The maintainer's phone switches to Dev. The second phone stays on Stable.
8. After review, publish `v0.2.0-dev.1`. It arrives on the Dev phone as "ready, tap to install", because the browser is still the installer of record.
9. Publish `v0.2.0-dev.2`. On Android 12+ it installs without a confirmation once the app is not in use.
10. The next stable release, approved by the maintainer, tests the Stable path on the second phone.

*Rollback:*
- There are no downgrades. A bad release is fixed by a newer one.
- A phone can turn off automatic updates.
- Withholding the approval stops a stable release before it is published.

## Test strategy

**JVM, `release-client`, against MockWebServer:**
- version parsing (stable and dev), ordering across both, and codes, with the same examples as the build;
- `latest(Stable)` and `latest(Dev)`: pre-releases ignored or included, drafts dropped, the highest version chosen, an available release, 404, a non-version tag, a missing asset or digest, 403/429 rate limit, a server error and a network failure;
- that the request carries no `Authorization` header;
- `download()` for a match, a mismatch, a wrong size, an interrupted body, and a redirect;
- that no `.part` file is left behind.

This meets the pure-module thresholds of 90% lines and 80% branches.

**Robolectric, `app`:**
- `UpdatePreferences` defaults and persistence, including the channel.
- `UpdateScheduler` with `work-testing`: the periodic and start work only when `automatic` is on and `UPDATER` is true, the cancel on turning it off, and the manual work allowing mobile data.
- `UpdateWorker` with a fake client:
  - newer, same and rejected versions;
  - an existing ready file;
  - a mismatch with no retry and no notification;
  - the manual outcome data.
- `AppUse` and `installWhenIdle`: work enqueued and cancelled with activity start and stop and with timers.
- `UpdateInstaller` with Robolectric's `ShadowPackageInstaller`:
  - the session parameters per API level (29, 31, 34);
  - the "not allowed" path when installs are not permitted.
- `InstallResultReceiver` for each status: the notification posted and its intent, ready cleared, and the version rejected.
- The message after an update: shown once, and not on a first install.
- Account screen UI tests in English and German: version, channel and its waiting hint, switch, check outcomes, ready update with "Install now", the "not allowed" hint. Debug builds show only the version.

These keep the app's threshold of 70%.

**Build:**
- Assembling with `-Pkombu.version=1.2.3` and `0.2.0-dev.3` gives the right names and codes.
- Malformed values fail, which the tasks check once with Gradle on the command line.

**Workflow:** the first stable run, with approval, and the first dev run show the two jobs, the certificate check and the absence of secrets in the build job.

**Device, done with the user:**
- the first release run with the real key;
- the first install from the browser;
- an update with a confirmation, then one without a confirmation on Android 12+;
- waiting while the app is open and while a timer exists;
- a test on Android 10, on a device or an emulator;
- the deferred device tests of `nextcloud-login` and `recipe-sync`.

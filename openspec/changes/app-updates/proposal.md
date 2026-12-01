# Proposal

## Why

Kombu now covers recipes, cooking and a shared shopping list, and a second household member is to use it on their own phone. So far the developer builds an APK by hand, signs it with the debug key and copies it over. That does not scale to two phones that should stay current, especially while the shopping list still changes every few days.

The two phones also need different things:
- The developer wants every reviewed state quickly.
- The second household member should only get versions the maintainer has approved.
- The maintainer does not want to approve commits or merges, only stable releases.

So Kombu needs two release strands, `main` and `dev`, signed releases that anyone can download from the public repository, and an app that keeps itself current on the strand it follows.

## What Changes

- **Two branches:**
  - Development happens on `dev`. AI agents commit and push there without approval.
  - `main` changes only through a pull request from `dev` with green CI. An agent may merge it, but only at a commit that was published as a dev release, so `main` holds only reviewed states.
  - AGENTS.md and CONTRIBUTING.md state these rules. The same applies to the release rules below.
- **Stable releases:**
  - A tag `v<major>.<minor>.<patch>` on `main` starts a release run.
  - After the build, the run waits in a protected environment until the maintainer approves it.
  - Only then is the APK published as a GitHub release.
  - An agent may merge the pull request and push the tag, but never approves the run. The approval is the maintainer's only gate.
- **Dev releases:**
  - A tag `v<next>-dev.<n>` on `dev` starts a release run that publishes a GitHub pre-release without approval.
  - An agent may publish one only after CI is green and a code review at level high of everything since the last dev release has passed. Every important finding is fixed or rejected with a reason, and the release notes summarize the review.
- **Signing kept apart from the build:**
  - The APK is built from the tag's code without any secret.
  - A separate signing step only runs `apksigner` with the release key from encrypted environment secrets, and verifies the certificate against the fingerprint committed to the repository.
  - Project code never runs where the key is.
  - The regular CI run stays without secrets.
- **Version numbers from the tag:**
  - Dev versions are pre-releases of the next stable version, so `0.2.0-dev.3` is older than `0.2.0`.
  - The version code grows in that order.
  - Local builds keep a development version that is older than any release.
- **Automatic updates in the app:**
  - Release builds of Kombu follow a channel, "Stable" or "Dev". Stable is the default.
  - They look for a newer release in that channel about twice a day and at app start.
  - The APK is downloaded over an unmetered network and checked against GitHub's published digest, then installed in the background.
  - From Android 12 on, the install needs no confirmation once Kombu has installed itself once. Otherwise Android asks, through a notification.
  - Kombu does not install on its own while it is open or a cooking timer exists. Switching from Dev back to Stable waits until a stable release is newer, because Android does not downgrade.
  - After an update, Kombu says once which version it now runs.
  - The account screen shows the installed version, the channel, a switch for automatic updates and a "Check for updates" action. It offers to install a ready update at once.
  - Debug builds have no updater.
- **GitHub settings:** set up with `gh` after the maintainer's OK.
  - A ruleset for `main`: changes only by pull request with green CI, and no force push or deletion.
  - Immutable releases, so that no published APK can be replaced.
  - The environments `release`, with the maintainer as required reviewer, and `dev-release`, each holding the signing secrets for its tags only.
- **First distribution:**
  - Create the release key.
  - Publish the first stable release and install it on both phones, next to the existing debug build.
  - Test the update path with dev releases.
  - Run the checks deferred until the first distribution: the release APK with the real key, a test on Android 10, and the device tests of `nextcloud-login` and `recipe-sync`.

## Capabilities

### New Capabilities

- `app-updates`: how an installed release build finds, downloads, verifies and installs newer releases of its channel. This covers the channel choice, when it looks, what it shows, when it must not install, the user's controls, and errors.

### Modified Capabilities

- `build-system`: a new requirement for version names and codes derived from stable and dev release tags.
- `continuous-integration`:
  - "No secrets needed" is narrowed to the check run.
  - A new requirement covers stable and dev releases from tags: the build without secrets, the signing step without project code, the certificate check, the maintainer's approval for stable releases, and pre-releases for dev.

## Impact

- **New pure Kotlin module `release-client`:**
  - It reads the latest release of a channel from the GitHub REST API, compares versions, chooses the APK asset, and downloads it while checking its SHA-256 digest.
  - It is built on OkHttp and kotlinx.serialization, which the project already uses.
  - It comes with KDoc and tests against MockWebServer.
- **App:**
  - A worker that looks for and downloads updates, and an installer on Android's `PackageInstaller`.
  - A receiver for install results.
  - A notification channel for updates.
  - The version, channel, switch and actions on the account screen.
  - New string resources in English and German.
  - Only the release manifest gets `REQUEST_INSTALL_PACKAGES` and `UPDATE_PACKAGES_WITHOUT_USER_ACTION`.
- **Build:**
  - The application convention plugin reads the version from a Gradle property.
  - Build config fields hold the updater flag (off in debug) and the repository to look in. The repository defaults to the project's public repository and can be overridden for forks.
- **CI:** a new workflow `release.yml`. The existing `ci.yml` stays unchanged and also runs on `dev` and on pull requests.
- **Repository and process:**
  - The branch `dev`.
  - The SHA-256 fingerprint of the release certificate, which is public information.
  - The new rules in AGENTS.md and CONTRIBUTING.md.
  - The GitHub settings above.
  - The keystore and its passwords exist only on the maintainer's machine, in a backup, and as encrypted environment secrets.
- **Dependencies:** none new. No Google Play Services.
- **Quality gates:** unchanged. The new pure module gets the pure-module thresholds (90/80), and the app keeps 70.
- **Fixed decisions and rules this relies on:**
  - Distribution as an APK for the household first; stores come later, and the code stays without Google Play Services.
  - No own backend: releases live on the public GitHub repository.
  - R2: an update never loses local data. Unsynced changes stay in the database, Room migrations carry it over, and Kombu never installs on its own while the app is in use.
  - R4: no personal data in the repository. The project's public repository is the only address in it, and no keys or passwords are.
  - R5: all new texts come from string resources.

### Out of scope

- A separate GitHub identity for AI agents. The boundary between agents and the maintainer is a documented rule, and GitHub cannot enforce it while agents act with the maintainer's access.
- Builds for F-Droid or Google Play, where a store does the updating. A later store change adds a build variant without the updater (O24).
- Release notes shown in the app, rolling back to an older version, and more than two channels.
- Updating over mobile data. Only the manual check may download over a metered network.
- Removing the debug build from the developer's phone, and setting up the second household member's Nextcloud account and shares.

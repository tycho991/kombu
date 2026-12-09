# Spec Delta

## Purpose

Keeping every installed release build of Kombu on the latest published release without anyone thinking about it: looking for new releases of the public repository, downloading and verifying them, and installing them in the background at a moment when nobody is using the app.

## ADDED Requirements

### Requirement: Looking for updates
Release builds SHALL look for the latest release of their channel in the project's repository when the app starts and about every 12 hours, while an unmetered network is available and automatic updates are on. Drafts SHALL be ignored. A release SHALL count as an update only when its version is higher than the installed one. Requests SHALL carry no account or device data. Debug builds SHALL NOT look for updates.

#### Scenario: Newer release
- **WHEN** version 0.2.0 is installed and the latest release is `v0.3.0`
- **THEN** Kombu treats 0.3.0 as an update and downloads it

#### Scenario: Same or older release
- **WHEN** version 0.3.0 is installed and the latest release is `v0.3.0` or `v0.2.1`
- **THEN** Kombu does nothing

#### Scenario: Debug build
- **WHEN** a debug build runs
- **THEN** it never contacts the release server

### Requirement: Update channel
Release builds SHALL follow the channel Stable or Dev, Stable by default. Stable SHALL consider only stable releases, and Dev SHALL consider stable releases and pre-releases. Switching the channel SHALL take effect at the next check, and SHALL never install a version older than the installed one. Switching to Stable SHALL drop a dev update that is ready but not yet installed.

#### Scenario: Dev channel
- **WHEN** version 0.1.0 is installed on the Dev channel and the releases are `v0.1.0` and the pre-release `v0.2.0-dev.2`
- **THEN** Kombu treats 0.2.0-dev.2 as an update

#### Scenario: Stable channel ignores pre-releases
- **WHEN** version 0.1.0 is installed on the Stable channel and the releases are `v0.1.0` and the pre-release `v0.2.0-dev.2`
- **THEN** Kombu does nothing

#### Scenario: Back to Stable
- **WHEN** version 0.2.0-dev.2 is installed and the user switches to Stable while the latest stable release is `v0.1.0`
- **THEN** Kombu installs nothing until a stable release newer than 0.2.0-dev.2, such as `v0.2.0`, is published

### Requirement: Downloading and verifying an update
Kombu SHALL download an update's APK only over an unmetered network, except on a manual check. It SHALL install the APK only if its SHA-256 digest equals the one the release publishes. A release without an APK for Kombu or without a digest SHALL be skipped. A failed or mismatching download SHALL be deleted and tried again at the next check.

#### Scenario: Digest does not match
- **WHEN** the downloaded APK's SHA-256 digest differs from the published one
- **THEN** Kombu deletes the file, installs nothing and tries again at the next check

#### Scenario: Only mobile data
- **WHEN** an update is found while the phone has only mobile data
- **THEN** Kombu waits with the download until an unmetered network is available

#### Scenario: Release without APK
- **WHEN** the latest release has no APK for Kombu
- **THEN** Kombu treats it as no update

### Requirement: Installing in the background
Kombu SHALL install a verified update without user action where Android allows it. Where Android asks for confirmation, Kombu SHALL show a notification that opens the confirmation, and SHALL also open the confirmation at once when the user started the install with "Install now". It SHALL keep the downloaded update until it is installed or a newer release replaces it. Android's check that the update carries the same signing certificate SHALL never be bypassed.

#### Scenario: Android 12 or later after a first self-update
- **WHEN** Kombu has installed an update of itself before and a new verified update is ready on Android 12 or later
- **THEN** the update is installed without a confirmation

#### Scenario: Confirmation needed
- **WHEN** a verified update is ready on Android 10, or Kombu has not installed itself before
- **THEN** a notification says that an update is ready, and tapping it opens Android's confirmation

#### Scenario: Confirmation after "Install now"
- **WHEN** Android asks for a confirmation after the user tapped "Install now"
- **THEN** Android's confirmation opens at once, also without the notification permission, and the notification stays as a fallback until the install ends

#### Scenario: Confirmation dismissed
- **WHEN** the user dismisses Android's confirmation
- **THEN** the update stays ready, and Kombu offers it again at the next check

### Requirement: Not while in use
Kombu SHALL NOT start installing an update on its own while one of its screens is shown, or while a cooking timer exists. It SHALL install once neither holds. Recipes, shopping items and changes not yet uploaded, the sign-in, and the settings SHALL survive the update.

#### Scenario: Shopping in the store
- **WHEN** an update is ready while the user ticks off items in Kombu
- **THEN** Kombu installs it only after the user has left the app

#### Scenario: Cooking timer
- **WHEN** an update is ready while a cooking timer runs
- **THEN** Kombu installs it only after the timer has ended and was dismissed

#### Scenario: Changes not yet uploaded
- **WHEN** an update is installed while changes made offline are not uploaded yet
- **THEN** after the update the changes are still there and are uploaded with the next sync

### Requirement: After an update
On the first start after an update, Kombu SHALL say once which version it now runs.

#### Scenario: Message after an update
- **WHEN** Kombu was updated from 0.2.0 to 0.3.0 and the user opens it
- **THEN** a message says that Kombu was updated to 0.3.0, and it does not appear on the next start

### Requirement: Version and update controls
The settings screen SHALL show the installed version. In release builds it SHALL offer the channel, a switch for automatic updates, on by default, and an action to check for updates now. With the switch off, Kombu SHALL NOT contact the release server nor install an update on its own; a ready update is then offered only on the settings screen. A manual check SHALL say whether Kombu is up to date, an update is ready, or the check failed. A ready update SHALL be offered for installing at once.

#### Scenario: Automatic updates off
- **WHEN** the user turns automatic updates off
- **THEN** Kombu no longer looks for updates by itself, and the manual check still works

#### Scenario: Manual check, up to date
- **WHEN** the user checks for updates and no newer release exists
- **THEN** Kombu says that it is up to date

#### Scenario: Manual check on mobile data
- **WHEN** the user checks for updates with only mobile data and a newer release exists
- **THEN** Kombu downloads and verifies it, says that version 0.3.0 is ready, and offers to install it now

#### Scenario: Installing at once
- **WHEN** an update is ready and the user chooses to install it on the settings screen
- **THEN** Kombu starts the install right away, and Android ends the running app to replace it

#### Scenario: Manual check without network
- **WHEN** the user checks for updates without network
- **THEN** Kombu says that the check failed and why

### Requirement: Permission to install
When Android does not allow Kombu to install apps, Kombu SHALL say so on the settings screen and in the notification for a ready update, and SHALL offer to open the system setting where the user allows it. Automatic checks that fail for other reasons, such as a missing network or a server limit, SHALL NOT be shown and SHALL be retried at the next check.

#### Scenario: Install not allowed
- **WHEN** an update is ready and Kombu may not install apps
- **THEN** the notification and the settings screen say so, and offer to open the setting

#### Scenario: Server limit
- **WHEN** an automatic check is refused by the server
- **THEN** Kombu shows nothing and tries again at the next check

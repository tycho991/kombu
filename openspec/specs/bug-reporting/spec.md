# bug-reporting Specification

## Purpose

Lets people who use Kombu report bugs and wishes from inside the app as GitHub issues in the project's repository, with an app state and an error log free of personal data, sent only after they have seen and confirmed exactly what goes out.

## Requirements

### Requirement: Turning the reporter on
The settings screen's section "App" SHALL offer a switch to report bugs and wishes, off by default. While it is off, Kombu SHALL show no report button and no crash prompt, and SHALL NOT contact GitHub for reports.

#### Scenario: Default
- **WHEN** Kombu is installed and the user opens the section "App"
- **THEN** the switch to report bugs and wishes is off, and no screen shows a report button

#### Scenario: Turning it on
- **WHEN** the user turns the switch on
- **THEN** the report button appears over every screen of Kombu

### Requirement: Builds without a report target
A build SHALL have a reporter only when both the target repository and the client ID of the GitHub App are configured. Without them, the section "App" SHALL show no switch and Kombu SHALL offer no report function.

#### Scenario: A fork without configuration
- **WHEN** Kombu is built without a report repository or client ID
- **THEN** the section "App" shows no switch for reports, and no screen shows a report button

### Requirement: Report button over every screen
While the reporter is on, Kombu SHALL show a small, semi-transparent report button at the right edge at half the screen height over every screen of Kombu, signed in or not, with a content description. Tapping it SHALL open the report sheet and remember the screen it was tapped on.

#### Scenario: In cooking mode
- **WHEN** the reporter is on and the user is in cooking mode
- **THEN** the report button is shown at the right edge, and tapping it opens the report sheet with the screen "cooking mode"

#### Scenario: On the login screen
- **WHEN** the reporter is on and nobody is signed in to Nextcloud
- **THEN** the login screen shows the report button too

### Requirement: The report sheet
The report sheet SHALL ask for the kind of report (bug or wish), a title and a description. Kombu SHALL offer sending only when the title is not blank.

#### Scenario: Title missing
- **WHEN** the user writes a description but leaves the title blank
- **THEN** Kombu does not offer sending

### Requirement: App state and error log are optional
The report sheet SHALL offer to include the app state and the error log, each with its own checkbox. Both SHALL be on for a bug and off for a wish, and the user SHALL be able to change each before sending.

#### Scenario: A wish
- **WHEN** the user chooses the kind "wish"
- **THEN** the app state and the error log are not included unless the user turns them on

#### Scenario: A bug without the log
- **WHEN** the user reports a bug and turns the error log off
- **THEN** the sent issue contains the app state and no error log

### Requirement: Preview before sending
Before sending, Kombu SHALL show the full text of the issue as it will be sent, including the app state and the error log when included, and SHALL say that issues on GitHub are public. Kombu SHALL send only after the user confirms in this preview.

#### Scenario: Preview
- **WHEN** the user has written a bug report and chooses to send it
- **THEN** Kombu shows the title and the complete text with the app state and the error log, and the note that the issue will be public, and sends nothing yet

#### Scenario: Back from the preview
- **WHEN** the user leaves the preview without confirming
- **THEN** nothing is sent, and the report sheet shows the draft unchanged

### Requirement: Contents of the app state
The app state SHALL hold: app version, channel and build type; Android version and API level, device manufacturer and model, and the app language; the area and screen the report was started on; whether a Nextcloud account is signed in; the time and outcome of the last sync per area; and the number of pending changes and conflicts per area.

#### Scenario: A bug in the shopping list
- **WHEN** the user reports a bug from the shopping list while two items are not uploaded and the last sync failed for lack of network
- **THEN** the app state names the area "shopping" and the screen "shopping list", two pending changes in shopping, and the last sync outcome "offline"

### Requirement: No personal data in the app state
The app state SHALL NOT contain the server address, the login or display name, any e-mail address, or the name or text of any recipe, item, list, calendar, meal, chore, room or person, nor any identifier that the server assigned.

#### Scenario: Signed in to a server
- **WHEN** the user is signed in as `alex` on `cloud.example.org` with the shopping list `Weekly` open and reports a bug
- **THEN** the app state says that an account is signed in and names the screen "shopping list", and neither `alex`, `cloud.example.org` nor `Weekly` appears anywhere in the app state

### Requirement: Signing in to GitHub
Before the first report is sent, Kombu SHALL sign in to GitHub with the device flow: it SHALL show the user code, copy it to the clipboard, open the GitHub verification page in the browser and wait until the user has allowed Kombu. The user SHALL be able to cancel at any time.

#### Scenario: First report
- **WHEN** the user confirms the first report and is not signed in to GitHub
- **THEN** Kombu shows a code like `WDJB-MJHT`, copies it, opens the GitHub verification page, and sends the report once the user has allowed Kombu there

#### Scenario: Denied
- **WHEN** the user refuses Kombu's access on GitHub
- **THEN** Kombu says that the sign-in was refused, sends nothing, and keeps the draft

#### Scenario: Code expired
- **WHEN** the user does not enter the code before it expires
- **THEN** Kombu says that the code expired, offers to start the sign-in again, and keeps the draft

### Requirement: The GitHub sign-in stays
Kombu SHALL store the GitHub sign-in encrypted on the device and SHALL NOT include it in backups. It SHALL renew an expired sign-in by itself. If renewing fails, Kombu SHALL ask the user to sign in again and keep the draft. Signing out of Nextcloud SHALL NOT sign out of GitHub.

#### Scenario: The next report
- **WHEN** the user signed in to GitHub last week and sends a new report
- **THEN** Kombu sends it without asking to sign in again

#### Scenario: Renewal refused
- **WHEN** GitHub refuses to renew the stored sign-in
- **THEN** Kombu asks the user to sign in to GitHub again and keeps the draft

### Requirement: Signing out of GitHub
While signed in to GitHub, the section "App" SHALL show the GitHub account name and offer to sign out. Signing out SHALL delete the stored sign-in from the device and SHALL say where on GitHub the user can revoke Kombu's access.

#### Scenario: Signing out
- **WHEN** the user signs out of GitHub in the section "App"
- **THEN** the stored sign-in is deleted, the next report asks to sign in again, and Kombu names the GitHub page for revoking access

### Requirement: Sending a report
After confirming, Kombu SHALL create the issue in the configured repository as the signed-in GitHub user and SHALL then show the issue number with an action that opens the issue in the browser. After a successful send, the draft SHALL be removed.

#### Scenario: Sent
- **WHEN** the user confirms a bug report while online and signed in to GitHub
- **THEN** the issue is created, Kombu shows its number, and offers to open it in the browser

### Requirement: A failed send keeps the draft
When a report cannot be sent, Kombu SHALL keep the draft, say why (no network, GitHub refused the report, the repository takes no issues, or GitHub could not be reached), and offer to try again. Kombu SHALL NOT send reports in the background.

#### Scenario: Offline
- **WHEN** the user confirms a report without network
- **THEN** Kombu says that there is no network, keeps the draft, and sends nothing later by itself

#### Scenario: Refused as spam
- **WHEN** GitHub refuses the report
- **THEN** Kombu says that GitHub refused the report, keeps the draft, and offers to try again

### Requirement: Drafts survive
Kombu SHALL keep an unsent draft when the report sheet is closed, when Kombu is ended and when it crashes, and SHALL offer it again the next time the report sheet opens. The user SHALL be able to discard the draft.

#### Scenario: Closed and reopened
- **WHEN** the user writes a report, closes the sheet, ends Kombu and later taps the report button
- **THEN** the sheet shows the draft as it was

#### Scenario: Discarding
- **WHEN** the user discards the draft
- **THEN** the sheet is empty the next time it opens

### Requirement: Crash prompt at the next start
When the reporter is on and Kombu ended with a crash, Kombu SHALL ask at the next start whether to report it, once per crash. While the report sheet is open or opening, the prompt SHALL wait until it closes. Accepting SHALL open the report sheet as a bug with the app state and the error log included, and the crash in the log.

#### Scenario: After a crash
- **WHEN** Kombu crashed while the reporter was on, and the user starts it again
- **THEN** Kombu says that it ended unexpectedly and offers to report it

#### Scenario: Declined
- **WHEN** the user declines the crash prompt
- **THEN** the prompt does not appear again for the same crash

#### Scenario: Reporter off
- **WHEN** Kombu crashed while the reporter was off
- **THEN** the next start shows no crash prompt

#### Scenario: Sheet open
- **WHEN** the user opens the report sheet right after starting Kombu, before the crash prompt shows, and closes it later
- **THEN** the crash prompt shows when the sheet closes, not over it

#### Scenario: Reported by hand
- **WHEN** the crash prompt waits for the open sheet and the user sends a report with the error log from it
- **THEN** the crash prompt still shows when the sheet closes, because Kombu cannot tell whether the report held the crash

### Requirement: The issue text
An issue from Kombu SHALL have the user's title, and a text that holds the user's description, the app state and the error log when included, each folded under its own heading, and a hidden marker naming the kind of report. The text SHALL be written in English apart from what the user wrote.

#### Scenario: A bug with state and log
- **WHEN** a bug with app state and error log is sent
- **THEN** the issue text starts with the description, then a folded section "App state", then a folded section "Error log", and contains the marker for the kind "bug"

### Requirement: Labels for reports from the app
The repository SHALL label a newly opened issue that carries Kombu's marker as `bug` for the kind "bug" and `enhancement` for the kind "wish". It SHALL do so without any secret beyond the repository's own workflow token.

#### Scenario: A wish from the app
- **WHEN** a user without push access sends a wish from Kombu
- **THEN** the issue receives the label `enhancement` shortly after it was opened

### Requirement: Issue forms in the repository
The repository SHALL offer issue forms for a bug and for a wish with the same sections as a report from Kombu: description, and for a bug the app version, Android version and device. Blank issues SHALL stay possible.

#### Scenario: Reporting on github.com
- **WHEN** someone opens a new issue on github.com
- **THEN** they can choose between the form for a bug, the form for a wish and a blank issue

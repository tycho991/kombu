## MODIFIED Requirements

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

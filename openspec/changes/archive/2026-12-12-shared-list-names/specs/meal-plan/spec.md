# Spec Delta

## MODIFIED Requirements

### Requirement: Choosing the plan calendar
Kombu SHALL offer a screen to choose the plan calendar. It SHALL show the account's calendars for events from the server with name and color, the share symbol for shared calendars (spec sharing, "Share symbol"), and whether the account may only read them. The user SHALL be able to choose one of them or create a new one by name, which Kombu then uses. Kombu SHALL use one plan calendar at a time and store the choice on the device.

#### Scenario: First open
- **WHEN** no plan calendar is chosen and the user opens the area "Plan"
- **THEN** the area explains the plan and offers to choose or create a plan calendar

#### Scenario: Choosing a shared calendar
- **WHEN** the user chooses the calendar `Essensplan` that another account shares
- **THEN** the area "Plan" shows the meals of `Essensplan` after the next sync

#### Scenario: Creating a calendar
- **WHEN** the user creates the calendar `Essensplan` while online
- **THEN** the calendar exists in Nextcloud, Kombu uses it as the plan, and the week view opens empty

#### Scenario: Choosing offline
- **WHEN** the user opens the screen without network
- **THEN** Kombu says that the account's calendars cannot be loaded, offers no new choice, and creates nothing

#### Scenario: Shared calendars are marked
- **WHEN** the user opens the plan calendar choice with the own calendar `Essensplan` shared with another account
- **THEN** `Essensplan` shows the share symbol and no text about sharing

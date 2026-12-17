# caldav-events Specification

## Purpose

Gives Kombu access to the calendars of the user's Nextcloud over CalDAV for events: finding, creating and describing calendars, and reading, writing and deleting events, with conflict detection and without losing any part of an event that Kombu does not use. The meal plan builds on it.

## Requirements

### Requirement: Find calendars for events
Kombu SHALL find the calendars of the signed-in account through its CalDAV principal: every collection whose supported components include events (VEVENT). For each calendar it SHALL report the address, name, color, description, a change tag, whether the account may write to it, and whether the account owns it. Collections for tasks only SHALL be left out.

#### Scenario: Own and shared calendars
- **WHEN** the account has a calendar of its own, a calendar shared by another account, and a task list that accepts tasks only
- **THEN** Kombu finds the two calendars, the shared one marked as not owned and by whether it may be written, and not the task list

#### Scenario: Calendar for events and tasks
- **WHEN** a collection accepts both events and tasks
- **THEN** Kombu finds it as a calendar for events

#### Scenario: No calendar
- **WHEN** the account has no collection that accepts events
- **THEN** Kombu finds no calendar and reports no error

### Requirement: Create a calendar
Kombu SHALL be able to create a calendar with a given name and color in the account's calendar home. The new collection SHALL accept events only.

#### Scenario: New calendar
- **WHEN** Kombu creates the calendar `Essensplan`
- **THEN** a collection named `Essensplan` that accepts events exists, and finding calendars reports it as owned and writable

### Requirement: Change a calendar's description
Kombu SHALL be able to replace the description of a calendar the account owns. For a calendar the account does not own, Kombu SHALL NOT send the change and SHALL report that only the owner may change it.

#### Scenario: Owner changes the description
- **WHEN** Kombu sets a new description on a calendar the account owns
- **THEN** finding calendars reports the new description, also for other accounts the calendar is shared with

#### Scenario: Shared calendar
- **WHEN** Kombu is asked to change the description of a calendar shared by another account
- **THEN** Kombu sends nothing and reports that only the owner may change it

### Requirement: Read events in a time range
Kombu SHALL list the events of a calendar that overlap a given time range, with the address and ETag of each, including recurring events with at least one occurrence in the range. It SHALL fetch the full content of given events in one request.

#### Scenario: Events of three weeks
- **WHEN** a calendar holds an event last month, two events this week and a weekly event that started a year ago, and Kombu lists the events of this week
- **THEN** Kombu lists the two events and the weekly event with their ETags, and fetching them returns their content with the same ETags

### Requirement: Write events without overwriting
Kombu SHALL create an event only if no resource exists at its address, and SHALL change or delete an event only if the server still holds the version with the ETag Kombu read. Otherwise Kombu SHALL report a conflict and change nothing. When the event is gone, Kombu SHALL report that. When the account may read the calendar but not write to it, Kombu SHALL report that the calendar is read-only and change nothing.

#### Scenario: Changed meanwhile
- **WHEN** Kombu read an event with ETag `"1"`, the event was changed on the server to ETag `"2"`, and Kombu writes its version with `If-Match: "1"`
- **THEN** the server keeps its version and Kombu reports a conflict

#### Scenario: Address taken
- **WHEN** Kombu creates an event at an address where an event already exists
- **THEN** the existing event is kept and Kombu reports a conflict

#### Scenario: Deleted meanwhile
- **WHEN** Kombu changes or deletes an event that no longer exists on the server
- **THEN** Kombu reports that the event is gone

#### Scenario: Read-only calendar
- **WHEN** Kombu writes an event to a calendar that another account shared read-only, and the server refuses it
- **THEN** the calendar stays unchanged and Kombu reports that the calendar is read-only

### Requirement: Events keep what Kombu does not use
Kombu SHALL read and write the summary, start, end, description, URL, unique id, sequence, the creation and modification time, and the meal properties of an event. Writing an event SHALL keep every other property, parameter and component exactly as read, including reminders, attendees, recurrence rules and the properties of other apps.

#### Scenario: Unknown properties survive
- **WHEN** Kombu reads an event with a reminder, a location and a property `X-OTHER-APP:value`, changes its summary and writes it
- **THEN** the written event has the new summary, and the reminder, the location and `X-OTHER-APP:value` unchanged

### Requirement: Events Kombu writes are readable elsewhere
An event Kombu creates SHALL be a valid iCalendar object with one VEVENT whose start and end carry the time zone of the device, with that time zone's definition included. Nextcloud Calendar and other CalDAV clients SHALL show it at the right local time with its summary and description.

#### Scenario: Dinner in Nextcloud Calendar
- **WHEN** Kombu creates an event `Linsensuppe` from 18:30 to 19:00 on 7 December in the zone `Europe/Berlin`
- **THEN** Nextcloud Calendar shows `Linsensuppe` on 7 December from 18:30 to 19:00 for an account in that zone

### Requirement: Recipe of an event
The recipe of an event SHALL be the text of its property `X-KOMBU-RECIPE`. Without that property, Kombu SHALL take the recipe id from the event's URL when it is a recipe link of the Cookbook web interface of the signed-in server. Setting a recipe SHALL write both `X-KOMBU-RECIPE` and the URL. Clearing it SHALL remove both.

#### Scenario: Recipe in its own property
- **WHEN** Kombu sets the recipe `1234` on an event and writes it
- **THEN** the event has `X-KOMBU-RECIPE:1234` and a URL that ends in `/index.php/apps/cookbook/#/recipe/1234` on the signed-in server

#### Scenario: Only the link
- **WHEN** an event has no `X-KOMBU-RECIPE` but the URL of the recipe `1234` in the Cookbook web interface of the signed-in server
- **THEN** reading it gives the recipe `1234`

#### Scenario: Link to another site
- **WHEN** an event has no `X-KOMBU-RECIPE` and a URL to another website
- **THEN** reading it gives no recipe and keeps the URL unchanged

### Requirement: Servings of an event
The servings of an event SHALL be the whole number in its property `X-KOMBU-SERVINGS`. Without that property, Kombu SHALL take them from a servings line of its description in English or German. Setting servings SHALL write the property and one servings line in the given wording. Clearing them SHALL remove both. Every other line of the description SHALL stay unchanged.

#### Scenario: Setting servings
- **WHEN** Kombu sets 4 servings with the wording `4 Portionen` on an event whose description is `Rest vom Sonntag`
- **THEN** the event has `X-KOMBU-SERVINGS:4` and a description with the lines `4 Portionen` and `Rest vom Sonntag`

#### Scenario: Changing servings written in another language
- **WHEN** an event has `X-KOMBU-SERVINGS:2` and the description line `2 servings`, and Kombu sets 3 servings with the wording `3 Portionen`
- **THEN** the event has `X-KOMBU-SERVINGS:3` and the line `3 Portionen` instead of `2 servings`, and no other servings line

#### Scenario: Only the line
- **WHEN** an event has no `X-KOMBU-SERVINGS` and the description line `6 Portionen`
- **THEN** reading it gives 6 servings

#### Scenario: Unreadable property
- **WHEN** an event has `X-KOMBU-SERVINGS:viele`
- **THEN** reading it gives no servings, and writing the event without changing its servings keeps the property unchanged

### Requirement: Event failures are reported, not thrown
Every call for calendars and events SHALL return a result that tells success from lost network, rejected credentials, a missing resource, a conflict, a read-only calendar and other server errors, and SHALL NOT throw for any of them.

#### Scenario: Rejected credentials
- **WHEN** the server answers a request for events with `401`
- **THEN** the call reports rejected credentials

### Requirement: Owner and sharing of calendars
For each calendar for events Kombu finds, it SHALL report the owner's display name when another account owns it, and for an own calendar whether it is shared with at least one other account or group.

#### Scenario: Shared calendar
- **WHEN** the account `sam` with the display name `Sam` shares the calendar `Essensplan` with the account
- **THEN** Kombu reports `Essensplan` as not owned, with the owner `Sam`

#### Scenario: Own calendar shared with others
- **WHEN** the account owns the calendar `Essensplan` and has shared it with another account
- **THEN** Kombu reports `Essensplan` as owned and shared

### Requirement: Names of shared calendars
For a calendar another account owns, Kombu SHALL report the name without the owner's display name that the server appends in parentheses, and only when it matches that owner exactly. Without an owner display name, it SHALL report the name as the server sends it.

#### Scenario: Suffix of the owner
- **WHEN** the server names the calendar shared by `Sam` as `Essensplan (Sam)`
- **THEN** Kombu reports the name `Essensplan`

#### Scenario: Other parentheses
- **WHEN** the server names a calendar shared by `Sam` as `Grillen (Samstag)`
- **THEN** Kombu reports the name `Grillen (Samstag)`

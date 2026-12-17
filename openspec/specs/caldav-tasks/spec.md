# caldav-tasks Specification

## Purpose

Gives Kombu access to the task lists of the user's Nextcloud over CalDAV: finding, creating, reading, writing and deleting task lists and tasks, with conflict detection and without losing any part of a task that Kombu does not use. Shopping lists and chores build on it.

## Requirements

### Requirement: Find task lists
Kombu SHALL find the task lists of the signed-in account through its CalDAV principal: every collection whose supported components include tasks (VTODO). For each list it SHALL report the address, name, color, a change tag, and whether the account may write to it. Collections for events only SHALL be left out.

#### Scenario: Own and shared lists
- **WHEN** the account has a task list of its own, a task list shared by another account, and a calendar for events only
- **THEN** Kombu finds the two task lists, the shared one marked by whether it may be written, and not the calendar

#### Scenario: No task list
- **WHEN** the account has no collection that accepts tasks
- **THEN** Kombu finds no task list and reports no error

### Requirement: Create a task list
Kombu SHALL be able to create a task list with a given name in the account's calendar home. The new collection SHALL accept tasks only.

#### Scenario: New list
- **WHEN** Kombu creates the list `Einkauf`
- **THEN** a collection named `Einkauf` that accepts tasks exists, and finding task lists reports it

### Requirement: Read tasks
Kombu SHALL list the tasks of a task list with the address and ETag of each, and SHALL fetch the full content of given tasks in one request.

#### Scenario: Tasks with ETags
- **WHEN** a list holds three tasks
- **THEN** Kombu lists three addresses with their ETags, and fetching them returns their content with the same ETags

### Requirement: Write tasks without overwriting
Kombu SHALL create a task only if no task exists at its address, and SHALL change or delete a task only if the server still holds the version with the ETag Kombu read. When the server holds another version, Kombu SHALL report a conflict and change nothing. When the account may read the list but not write to it, Kombu SHALL report that the list is read-only, not that the task is gone, and change nothing.

#### Scenario: Changed meanwhile
- **WHEN** Kombu read a task with ETag `"1"`, the task was changed on the server to ETag `"2"`, and Kombu writes its version with `If-Match: "1"`
- **THEN** the server keeps its version and Kombu reports a conflict

#### Scenario: Address taken
- **WHEN** Kombu creates a task at an address where a task already exists
- **THEN** the existing task is kept and Kombu reports a conflict

#### Scenario: Deleted meanwhile
- **WHEN** Kombu changes or deletes a task that no longer exists on the server
- **THEN** Kombu reports that the task is gone

#### Scenario: Read-only list
- **WHEN** Kombu creates, changes or deletes a task in a list that another account shared read-only, and the server answers `404`
- **THEN** the list stays unchanged and Kombu reports that the list is read-only

### Requirement: Tasks keep what Kombu does not use
Kombu SHALL read and write the summary, categories, status, completion time, location, geo position, unique id, the creation and modification time, the quantity, the due date, the relations to other tasks, and the chore and completion properties of a task. Writing a task SHALL keep every other property, parameter and component exactly as read, including those of other apps, and SHALL produce content that other CalDAV clients read.

#### Scenario: Unknown properties survive
- **WHEN** Kombu reads a task with a reminder, a priority and a property `X-OTHER-APP:value`, changes its status to completed and writes it
- **THEN** the written task has the new status and completion time, and the reminder, the priority and `X-OTHER-APP:value` unchanged

#### Scenario: Readable elsewhere
- **WHEN** Kombu creates a task with the summary `Milch` and the category `Kühlregal`
- **THEN** the content is a valid iCalendar object with one VTODO, which Nextcloud Tasks shows as `Milch` in the category `Kühlregal`

### Requirement: Task quantity
The quantity of a task SHALL be the text of its property `X-KOMBU-QUANTITY`. A task without that property SHALL have no quantity, and clearing the quantity SHALL remove the property.

#### Scenario: Quantity in its own property
- **WHEN** Kombu sets the quantity `500 g` on the task `Mehl` and writes it
- **THEN** the task has the summary `Mehl` and the property `X-KOMBU-QUANTITY:500 g`, and reading it again gives the quantity `500 g`

#### Scenario: Clearing the quantity
- **WHEN** Kombu clears the quantity of a task with `X-KOMBU-QUANTITY:2`
- **THEN** the written task has no `X-KOMBU-QUANTITY` property and every other property unchanged

### Requirement: Failures are reported, not thrown
Every call SHALL return a result that tells success from lost network, rejected credentials, a missing resource, a conflict and other server errors, and SHALL NOT throw for any of them.

#### Scenario: Rejected credentials
- **WHEN** the server answers a request with `401`
- **THEN** the call reports rejected credentials

### Requirement: Task due date
Kombu SHALL read the due date of a task from `DUE`, as a date or a date with time, and SHALL write it as an all-day date. Clearing the due date SHALL remove `DUE`. Writing a due date SHALL keep a start date only when it lies before it, and SHALL otherwise remove the start date.

#### Scenario: All-day due date
- **WHEN** Kombu sets the due date 10 March 2027 on a task
- **THEN** the task has `DUE;VALUE=DATE:20270310`, and reading it gives 10 March 2027

#### Scenario: Due date with time
- **WHEN** a task from another app has `DUE:20270310T180000Z`
- **THEN** Kombu reads its due date as the day of that time in the device's time zone

#### Scenario: Start after the new due date
- **WHEN** a task has `DTSTART` on 1 April and Kombu sets its due date to 10 March
- **THEN** the written task has no `DTSTART`, so that it stays valid

### Requirement: Task relations
Kombu SHALL read the `RELATED-TO` properties of a task with their unique id and relation type, where a missing type means parent, and SHALL be able to add one with the relation type sibling.

#### Scenario: Sibling relation
- **WHEN** Kombu adds a relation of the type sibling to the unique id `chore-1`
- **THEN** the task has `RELATED-TO;RELTYPE=SIBLING:chore-1`, and reading it gives `chore-1` with the type sibling

### Requirement: Chore and completion properties
The interval of a chore SHALL be the text of `X-KOMBU-INTERVAL`, its chosen months the text of `X-KOMBU-MONTHS` as month numbers from 1 to 12 separated by commas, escaped like any text value, its anytime marker `X-KOMBU-ANYTIME`, and its effort the text of `X-KOMBU-EFFORT`. A completion SHALL carry `X-KOMBU-DONE` and its person in `X-KOMBU-DONE-BY`, whose value is the login name and whose parameter `CN` is the display name. Clearing one SHALL remove its property.

#### Scenario: Person of a completion
- **WHEN** Kombu sets the person `alex` with the display name `Alex` on a completion
- **THEN** the task has `X-KOMBU-DONE-BY;CN=Alex:alex`, and reading it gives `alex` and `Alex`

#### Scenario: Other apps keep them
- **WHEN** another app changes the summary of a chore with `X-KOMBU-INTERVAL:P1W` and keeps unknown properties
- **THEN** Kombu still reads the interval of one week

#### Scenario: Chosen months
- **WHEN** Kombu sets the months October and April on a chore
- **THEN** the task has `X-KOMBU-MONTHS:4\,10`, and reading `X-KOMBU-MONTHS: 10, 4,4` or `X-KOMBU-MONTHS:10\,4\,4` gives April and October

#### Scenario: Anytime marker
- **WHEN** Kombu marks a chore as anytime and later clears the marker
- **THEN** the task first has `X-KOMBU-ANYTIME:1` and then no `X-KOMBU-ANYTIME`

### Requirement: Owner and sharing of task lists
For each task list Kombu finds, it SHALL report whether the account owns it, the owner's display name when another account owns it, and for an own list whether it is shared with at least one other account or group. A list without an owner on the server SHALL count as owned.

#### Scenario: Shared list
- **WHEN** the account `sam` with the display name `Sam` shares the list `Einkauf` with the account
- **THEN** Kombu reports `Einkauf` as not owned, with the owner `Sam`

#### Scenario: Own list shared with others
- **WHEN** the account owns the list `Haushalt` and has shared it with a group
- **THEN** Kombu reports `Haushalt` as owned and shared

#### Scenario: Own list not shared
- **WHEN** the account owns the list `Drogerie` and has shared it with nobody
- **THEN** Kombu reports `Drogerie` as owned and not shared

### Requirement: Names of shared task lists
For a task list another account owns, Kombu SHALL report the name without the owner's display name that the server appends in parentheses, and only when it matches that owner exactly. Without an owner display name, it SHALL report the name as the server sends it.

#### Scenario: Suffix of the owner
- **WHEN** the server names the list shared by `Sam` as `Einkauf (Sam)`
- **THEN** Kombu reports the name `Einkauf`

#### Scenario: Other parentheses
- **WHEN** the server names a list shared by `Sam` as `Party (Samstag)`
- **THEN** Kombu reports the name `Party (Samstag)`

#### Scenario: Server without owner names
- **WHEN** the server reports a shared list `Einkauf (Sam)` without an owner display name
- **THEN** Kombu reports the name `Einkauf (Sam)`, the list as not owned, and no owner name

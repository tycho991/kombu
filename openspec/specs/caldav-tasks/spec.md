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
Kombu SHALL read and write the summary, categories, status, completion time, location, geo position, unique id, the creation and modification time, and the quantity of a task. Writing a task SHALL keep every other property, parameter and component exactly as read, including those of other apps, and SHALL produce content that other CalDAV clients read.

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

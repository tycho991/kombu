# Spec Delta

## MODIFIED Requirements

### Requirement: Tasks keep what Kombu does not use
Kombu SHALL read and write the summary, categories, status, completion time, location, geo position, unique id, the creation and modification time, the quantity, the due date, the relations to other tasks, and the chore and completion properties of a task. Writing a task SHALL keep every other property, parameter and component exactly as read, including those of other apps, and SHALL produce content that other CalDAV clients read.

#### Scenario: Unknown properties survive
- **WHEN** Kombu reads a task with a reminder, a priority and a property `X-OTHER-APP:value`, changes its status to completed and writes it
- **THEN** the written task has the new status and completion time, and the reminder, the priority and `X-OTHER-APP:value` unchanged

#### Scenario: Readable elsewhere
- **WHEN** Kombu creates a task with the summary `Milch` and the category `Kühlregal`
- **THEN** the content is a valid iCalendar object with one VTODO, which Nextcloud Tasks shows as `Milch` in the category `Kühlregal`

## ADDED Requirements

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
The interval of a chore SHALL be the text of `X-KOMBU-INTERVAL`, its effort the text of `X-KOMBU-EFFORT`. A completion SHALL carry `X-KOMBU-DONE` and its person in `X-KOMBU-DONE-BY`, whose value is the login name and whose parameter `CN` is the display name. Clearing one SHALL remove its property.

#### Scenario: Person of a completion
- **WHEN** Kombu sets the person `alex` with the display name `Alex` on a completion
- **THEN** the task has `X-KOMBU-DONE-BY;CN=Alex:alex`, and reading it gives `alex` and `Alex`

#### Scenario: Other apps keep them
- **WHEN** another app changes the summary of a chore with `X-KOMBU-INTERVAL:P1W` and keeps unknown properties
- **THEN** Kombu still reads the interval of one week

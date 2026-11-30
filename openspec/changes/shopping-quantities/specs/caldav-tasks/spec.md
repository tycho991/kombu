# Spec Delta

## ADDED Requirements

### Requirement: Task quantity
The quantity of a task SHALL be the text of its property `X-KOMBU-QUANTITY`. A task without that property SHALL have no quantity, and clearing the quantity SHALL remove the property.

#### Scenario: Quantity in its own property
- **WHEN** Kombu sets the quantity `500 g` on the task `Mehl` and writes it
- **THEN** the task has the summary `Mehl` and the property `X-KOMBU-QUANTITY:500 g`, and reading it again gives the quantity `500 g`

#### Scenario: Clearing the quantity
- **WHEN** Kombu clears the quantity of a task with `X-KOMBU-QUANTITY:2`
- **THEN** the written task has no `X-KOMBU-QUANTITY` property and every other property unchanged

## MODIFIED Requirements

### Requirement: Tasks keep what Kombu does not use
Kombu SHALL read and write the summary, categories, status, completion time, location, geo position, unique id, the creation and modification time, and the quantity of a task. Writing a task SHALL keep every other property, parameter and component exactly as read, including those of other apps, and SHALL produce content that other CalDAV clients read.

#### Scenario: Unknown properties survive
- **WHEN** Kombu reads a task with a reminder, a priority and a property `X-OTHER-APP:value`, changes its status to completed and writes it
- **THEN** the written task has the new status and completion time, and the reminder, the priority and `X-OTHER-APP:value` unchanged

#### Scenario: Readable elsewhere
- **WHEN** Kombu creates a task with the summary `Milch` and the category `Kühlregal`
- **THEN** the content is a valid iCalendar object with one VTODO, which Nextcloud Tasks shows as `Milch` in the category `Kühlregal`

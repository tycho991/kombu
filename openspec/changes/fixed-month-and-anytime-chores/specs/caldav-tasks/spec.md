# Spec Delta

## MODIFIED Requirements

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

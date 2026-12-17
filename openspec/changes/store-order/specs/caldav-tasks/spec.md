## ADDED Requirements

### Requirement: Learned order on a store link
A store link SHALL hold the learned order of its store as one `X-KOMBU-STORE-AISLE` property per category, with the value `<visits> <sum of places> <category>`: two whole numbers, each followed by one space, and the category name. Kombu SHALL ignore values that do not fit, keep them unchanged when it writes the task, and treat categories that differ only in case as one.

#### Scenario: Writing the order
- **WHEN** Kombu notes that `Kühlregal` came at places 2 and 3 in two visits
- **THEN** the store link has `X-KOMBU-STORE-AISLE:2 5 Kühlregal`

#### Scenario: Reading the order
- **WHEN** a store link has `X-KOMBU-STORE-AISLE:2 5 Kühlregal`, `X-KOMBU-STORE-AISLE:1 0 Obst & Gemüse` and `X-KOMBU-STORE-AISLE:oops`
- **THEN** Kombu reads the average place 2.5 for `Kühlregal` and 0 for `Obst & Gemüse`, and keeps the third line unchanged

#### Scenario: Other apps
- **WHEN** another app shows a store link with learned order
- **THEN** it shows a completed task named like the store, and the order properties do not change its title or notes

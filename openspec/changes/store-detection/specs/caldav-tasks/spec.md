## ADDED Requirements

### Requirement: Store of a task
The store of a task SHALL be the text of `X-KOMBU-STORE`: the OpenStreetMap identity of the store as its element type and number, such as `node/123` or `way/456`. Clearing the store of a task SHALL remove `X-KOMBU-STORE` together with its `LOCATION` and `GEO`. A value that is no such identity SHALL give no store and SHALL be kept unchanged.

#### Scenario: Store on an item
- **WHEN** Kombu records the store `way/456` named `Markt am Platz, Hauptstraße 1` at 52.52, 13.405 on a task
- **THEN** the task has `X-KOMBU-STORE:way/456`, `LOCATION:Markt am Platz\, Hauptstraße 1` and `GEO:52.52;13.405`, and reading it gives that store

#### Scenario: Clearing the store
- **WHEN** Kombu clears the store of a task with `X-KOMBU-STORE`, `LOCATION` and `GEO`
- **THEN** the written task has none of the three and every other property unchanged

#### Scenario: Unreadable identity
- **WHEN** a task has `X-KOMBU-STORE:somewhere`
- **THEN** Kombu reads no store from it and keeps the property unchanged when it writes the task

### Requirement: Store link entries
A store link SHALL be a completed task with `X-KOMBU-STORE`, the marker `X-KOMBU-STORE-LINK`, its center in `GEO`, its radius in whole meters in `X-KOMBU-STORE-RADIUS`, and its name and address in `LOCATION`. A task without `X-KOMBU-STORE-LINK` SHALL NOT be a store link.

#### Scenario: Store link
- **WHEN** Kombu writes a link of the store `way/456` with a radius of 60 m
- **THEN** the task is completed and has `X-KOMBU-STORE:way/456`, `X-KOMBU-STORE-LINK:1`, `X-KOMBU-STORE-RADIUS:60` and the store's `GEO` and `LOCATION`

#### Scenario: An item is no link
- **WHEN** a ticked item has `X-KOMBU-STORE:way/456` but no `X-KOMBU-STORE-LINK`
- **THEN** Kombu reads it as an item bought in that store, not as a store link

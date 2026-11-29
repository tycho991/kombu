# Spec Delta

## ADDED Requirements

### Requirement: No downloads while tests run
Unit tests SHALL NOT download anything while they run. Runtime files the test framework needs, such as Robolectric's Android runtime jars, SHALL be resolved by the build as pinned dependencies before the tests start, so that they are cached like other dependencies and a missing file fails the build before any test runs.

#### Scenario: Runtime jars from the build
- **WHEN** the unit tests of an Android module run
- **THEN** Robolectric uses runtime jars that the build resolved, and makes no network request of its own

#### Scenario: Missing runtime jar
- **WHEN** the runtime jar for an SDK level cannot be resolved
- **THEN** the build fails before the tests run, naming the missing dependency

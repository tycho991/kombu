# Spec Delta

## ADDED Requirements

### Requirement: Tests clean up after themselves
A test SHALL stop the background work it started, such as the coroutines of the view models it created, before the next test begins. Tests that replace a shared dispatcher SHALL do so through one shared rule.

#### Scenario: View models cleared
- **WHEN** a view-model test ends
- **THEN** the scopes of the view models it created are cancelled before `Dispatchers.Main` is reset

#### Scenario: Next test unaffected
- **WHEN** many view-model tests run one after another in one JVM
- **THEN** none of them fails because work of an earlier test still uses `Dispatchers.Main`

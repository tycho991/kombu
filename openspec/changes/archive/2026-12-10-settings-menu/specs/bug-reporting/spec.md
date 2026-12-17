# Spec Delta

## MODIFIED Requirements

### Requirement: Turning the reporter on
The settings screen's section "App" SHALL offer a switch to report bugs and wishes, off by default. While it is off, Kombu SHALL show no report button and no crash prompt, and SHALL NOT contact GitHub for reports.

#### Scenario: Default
- **WHEN** Kombu is installed and the user opens the section "App"
- **THEN** the switch to report bugs and wishes is off, and no screen shows a report button

#### Scenario: Turning it on
- **WHEN** the user turns the switch on
- **THEN** the report button appears over every screen of Kombu

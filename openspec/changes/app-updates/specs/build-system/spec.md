# Spec Delta

## ADDED Requirements

### Requirement: Version from the release tag
A release build SHALL take its version from the tag `v<major>.<minor>.<patch>` for a stable release or `v<major>.<minor>.<patch>-dev.<n>` for a dev release, with minor and patch below 100 and n from 1 to 98. Every dev version SHALL be older than the stable version of the same number, and the version code SHALL follow this order. A build without a release version SHALL be older than every release. A malformed version SHALL fail the build.

#### Scenario: Stable version
- **WHEN** the release APK is built for the tag `v1.2.3`
- **THEN** its version name is `1.2.3`, and its version code is higher than that of `v1.2.2` and of `v1.2.3-dev.5`, and lower than that of `v1.3.0-dev.1`

#### Scenario: Dev version
- **WHEN** the release APK is built for the tag `v0.2.0-dev.3`
- **THEN** its version name is `0.2.0-dev.3`, and its version code is higher than that of `v0.2.0-dev.2` and of `v0.1.0`, and lower than that of `v0.2.0`

#### Scenario: Local build
- **WHEN** a developer builds without a release version
- **THEN** the APK has the development version, and every release counts as newer

#### Scenario: Malformed version
- **WHEN** the release version given is `1.2`, `1.100.0`, `1.2.3-dev.0`, `1.2.3-dev.99` or `1.2.3-beta.1`
- **THEN** the build fails and names the expected forms

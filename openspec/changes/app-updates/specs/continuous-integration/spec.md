# Spec Delta

## MODIFIED Requirements

### Requirement: No secrets needed
The automated check run SHALL succeed without any repository secrets, and it SHALL NOT sign release APKs. Signing SHALL happen only in the release run for a version tag.

#### Scenario: Pull request from a fork
- **WHEN** a pull request is opened from a fork, where secrets are not available
- **THEN** the automated run executes all checks normally

#### Scenario: Push to a branch
- **WHEN** a commit is pushed to any branch
- **THEN** the check run neither reads the release secrets nor produces a signed APK

## ADDED Requirements

### Requirement: Stable and dev releases
A tag `v<major>.<minor>.<patch>` on `main` or `v<major>.<minor>.<patch>-dev.<n>` on `dev` SHALL start a release run that runs all checks and builds the APK without secrets. A separate signing step SHALL sign it without running project code, with the key from secrets limited to that kind of tag, and SHALL verify the certificate against the committed fingerprint. Stable releases SHALL wait for the maintainer's approval; dev releases SHALL be pre-releases. A failure SHALL publish nothing.

#### Scenario: Stable release approved
- **WHEN** the tag `v0.3.0` is pushed on a commit of `main` whose checks pass, and the maintainer approves the run
- **THEN** a release `v0.3.0` appears with the signed APK, and GitHub shows the APK's SHA-256 digest

#### Scenario: Stable release not approved
- **WHEN** the tag `v0.3.0` is pushed on `main` and nobody approves the run
- **THEN** nothing is published

#### Scenario: Dev release
- **WHEN** the tag `v0.3.0-dev.2` is pushed on a commit of `dev` whose checks pass
- **THEN** a pre-release `v0.3.0-dev.2` appears with the signed APK, without an approval

#### Scenario: Tag on the wrong branch
- **WHEN** a stable tag is pushed on a commit that is not on `main`, or a dev tag on a commit that is not on `dev`
- **THEN** the release run fails and publishes nothing

#### Scenario: Wrong key
- **WHEN** the secrets hold a key whose certificate differs from the committed fingerprint
- **THEN** the release run fails and publishes nothing

#### Scenario: Key out of reach of project code
- **WHEN** the build step of a release run executes the project's build scripts and tests
- **THEN** neither the key nor its passwords are available to it

# error-log Specification

## Purpose

Keeps a small record on the device of the errors and crashes Kombu ran into, built so that it holds no personal data, so that a bug report can say why something failed and not only that it did.

## Requirements

### Requirement: Errors that are recorded
Kombu SHALL record in the error log every sync run of an area that ends with a problem, every exception caught at a place where Kombu gives up an action, and every crash. Kombu SHALL record whether or not the reporter is on. The log SHALL stay on the device and SHALL leave it only as part of a report the user confirmed.

#### Scenario: Sync without network
- **WHEN** the shopping sync fails because the server cannot be reached
- **THEN** the error log gets an entry for the area "shopping" with the kind "offline"

#### Scenario: Reporter off
- **WHEN** the reporter is off and a sync run fails
- **THEN** the failure is recorded, and nothing is sent anywhere

### Requirement: Contents of an entry
An entry SHALL hold the time in UTC, the area, and the kind of error: Kombu's own problem kind with the HTTP status when there is one, or the class name of the exception and of its causes. For an exception, the entry SHALL name the places in Kombu's own code that it passed through, as class, method and line, at most eight.

#### Scenario: Server error
- **WHEN** the recipe sync stops because the server answered 503
- **THEN** the entry names the area "recipes", the kind "server error" and the status 503

#### Scenario: A caught exception
- **WHEN** an exception thrown inside a library is caught by Kombu's code
- **THEN** the entry names the exception's class and the classes of its causes, and up to eight places in Kombu's own code, and no place inside the library

### Requirement: No personal data in the log
An entry SHALL NOT contain the message of an exception, a URL, a host name, a request or response header or body, a login or display name, or the name or text of any recipe, item, list, calendar, meal, chore, room or person.

#### Scenario: Unknown host
- **WHEN** the sync fails with an exception whose message names the host `cloud.example.org`
- **THEN** the entry names the exception's class, and `cloud.example.org` appears nowhere in the log

#### Scenario: Exception with a recipe name
- **WHEN** an exception whose message contains the recipe name `Lentil soup` is recorded
- **THEN** `Lentil soup` appears nowhere in the log

### Requirement: Size of the log
The error log SHALL keep the 50 most recent entries and drop older ones.

#### Scenario: The 51st entry
- **WHEN** the log holds 50 entries and another error is recorded
- **THEN** the log holds the 50 most recent entries, and the oldest one is gone

### Requirement: The log survives a restart and a crash
The error log SHALL be kept on the device across restarts of Kombu and SHALL NOT be included in backups. A crash SHALL be recorded before the process ends, so that the next start finds it in the log and knows that the last run ended with a crash.

#### Scenario: Crash
- **WHEN** Kombu crashes with an exception
- **THEN** after the next start the log holds an entry of the kind "crash" with the exception's class and places in Kombu's code

#### Scenario: Restart
- **WHEN** the log holds three entries and Kombu is ended and started again
- **THEN** the log still holds the three entries

#### Scenario: Unreadable log
- **WHEN** the stored log cannot be read
- **THEN** Kombu starts with an empty log and does not crash

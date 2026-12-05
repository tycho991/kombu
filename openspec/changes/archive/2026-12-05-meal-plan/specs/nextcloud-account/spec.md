# Spec Delta

## MODIFIED Requirements

### Requirement: Logout revokes the app password
On logout Kombu SHALL ask the user to confirm and SHALL state how many local changes of recipes, tasks and meals are not uploaded yet. It SHALL then delete the stored credentials and all local recipe, task and meal data, including the choice of the plan calendar, and ask the server to revoke the app password. If the server cannot be reached, Kombu SHALL still sign out locally and tell the user that the app password is still listed in Nextcloud and can be removed there.

#### Scenario: Logout online
- **WHEN** the user confirms logout and the server is reachable
- **THEN** the app password is revoked on the server, the local credentials, recipes, task lists and meals are deleted and Kombu shows the login screen

#### Scenario: Logout offline
- **WHEN** the user confirms logout and the server cannot be reached
- **THEN** the local credentials, recipes, task lists and meals are deleted, Kombu shows the login screen and a notice that the app password remains in the Nextcloud security settings

#### Scenario: Logout with pending changes
- **WHEN** the user starts logout while three local changes are not uploaded
- **THEN** the confirmation says that three changes will be lost, and nothing is deleted unless the user confirms

#### Scenario: Pending changes of recipes and tasks
- **WHEN** the user starts logout while one recipe change and two task changes are not uploaded
- **THEN** the confirmation says that three changes will be lost

#### Scenario: Pending meal changes
- **WHEN** the user starts logout while one task change and two meal changes are not uploaded
- **THEN** the confirmation says that three changes will be lost

#### Scenario: Logout cancelled
- **WHEN** the user does not confirm the logout
- **THEN** Kombu stays signed in and nothing is deleted

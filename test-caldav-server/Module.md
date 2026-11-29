# Module test-caldav-server

A CalDAV server in memory for tests, served through `MockWebServer`. It behaves like Nextcloud's CalDAV where Kombu depends on it: a principal with a calendar home, task lists and event calendars, ETags that change on every write, `412` for a failed `If-Match` or `If-None-Match`, `404` for missing objects and `403` for writes to read-only lists. Tests change its tasks like another client would and inject failures.

Use it only through test configurations, for example `testImplementation(project(":test-caldav-server"))`.

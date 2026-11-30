# Design

## Context

**Existing pieces.**

- `nextcloud-auth` provides `NextcloudCredentials` (server address, login name, app password) and the result types `NextcloudResult` and `NextcloudError`:
  - `Unreachable`, `CertificateRejected`, `Unauthorized`, `Maintenance`, `NotFound`, `ServerError` and others;
  - `OkHttpClient.fetch`, which maps I/O and TLS failures to them.
- `cookbook-client` shows the pattern for a pure client module: an `OkHttpClient` passed in, results instead of exceptions, and a fake server module for tests.

**Nextcloud's CalDAV.** Nextcloud serves CalDAV at `remote.php/dav`:

- The principal is `principals/users/<login>`.
- The calendar home is `calendars/<login>/`.
- Task lists are calendar collections whose `supported-calendar-component-set` contains `VTODO`.
- Shared collections appear in the sharee's home with their own path. Their `current-user-privilege-set` tells whether the account may write.
- Nextcloud returns `getctag` and `sync-token` for collections, and a strong `getetag` for each object.
- It answers `412 Precondition Failed` to a failed `If-Match` or `If-None-Match`.

**dav4jvm 5.0.0** is built on Ktor 3.6.0. Its `DavResource`, `DavCollection` and `DavCalendar` (package `at.bitfire.dav4jvm.ktor`) send PROPFIND, REPORT (`calendar-query`, `calendar-multiget`), PUT, DELETE and MKCALENDAR, and parse multistatus responses with an XML pull parser. It depends on Guava, spotbugs-annotations and xpp3.

**ical4j 4.1.1** parses and writes iCalendar into a model that keeps unknown properties, parameters and components.

## Goals / Non-Goals

**Goals:**

- One client, used through the same credentials and `OkHttpClient` as the Cookbook client.
- Conflict-safe writes; no lost properties.
- Tests on the JVM without a real server, and one manual check against a real Nextcloud.

**Non-Goals:**

- Storage, sync, UI and sharing (proposal).
- WebDAV-Sync (`sync-collection`): the next change decides whether it uses the change tag and ETag listing or `sync-token`.

## Decisions

### D0 Java 21 bytecode

Every maintained dav4jvm release, 3.0.0 and later, publishes Gradle metadata with `org.gradle.jvm.version` 21. A module built for 17, Kombu's level so far (design D3 of `project-scaffold`), cannot resolve it. The user chose to raise `TARGET_JVM` to 21 for all modules. The other options were:

- the unmaintained dav4jvm 2.2.1 from January 2023, built for OkHttp 4;
- a CalDAV client of Kombu's own.

The JDK was already 21. Android's D8 dexes Java 21 bytecode for minSdk 29, and Java 21 library APIs that Android lacks would only matter if code called them. The device test of the sync change runs dav4jvm, Guava and ical4j on a phone.

### D1 Dependencies

- **Repository:** `settings.gradle.kts` adds JitPack inside `exclusiveContent` with `includeGroup("com.github.bitfireAT")`, so that JitPack serves nothing else and dav4jvm comes from nowhere else.
- **Catalog:**
  - `dav4jvm = "5.0.0"`, the newest release at least two weeks old; 6.0.x was tagged in the last week.
  - `ktor = "3.6.0"`, matching dav4jvm, with `ktor-client-okhttp`.
  - `ical4j = "4.1.1"`.
- **No xpp3 in the APK:** `app` excludes `org.ogce:xpp3` from its runtime classpath, and dav4jvm then uses Android's own `org.xmlpull.v1` implementation. `caldav-client` keeps xpp3 for its JVM tests only. On the JVM it is a `testRuntimeOnly` dependency, and `api` exposure from dav4jvm is excluded. xpp3's license follows Apache 1.1, which the FSF counts as incompatible with the GPL, and the test classpath is not distributed.
- **ical4j on Android:** a resource `ical4j.properties` in `caldav-client` sets:
  - `net.fortuna.ical4j.timezone.cache.impl=net.fortuna.ical4j.util.MapTimeZoneCache`, to avoid JCache;
  - `net.fortuna.ical4j.timezone.update.enabled=false`, so that it never fetches time zones online.

  ical4j's runtime dependencies stay as declared (user decision). Whether Groovy is loaded at all on Android is checked by the device test of the sync change.

### D2 `CalDavClient`

`CalDavClient(httpClient: OkHttpClient)` builds a Ktor `HttpClient(OkHttp) { engine { preconfigured = httpClient } }`. TLS settings, timeouts and the user agent are therefore Kombu's. Authentication is a Basic header from `NextcloudCredentials.authorizationHeader()` on every request, as for Cookbook. dav4jvm's own auth providers are not used.

Calls return `NextcloudResult<T>`:

| Function | What it does |
|---|---|
| `taskLists(credentials): List<TaskList>` | PROPFIND `current-user-principal` on `remote.php/dav/`, then `calendar-home-set` on the principal, then PROPFIND depth 1 on the home with `resourcetype`, `displayname`, `calendar-color`, `supported-calendar-component-set`, `getctag`, `sync-token` and `current-user-privilege-set`; keeps collections that support `VTODO` |
| `createTaskList(credentials, name): TaskList` | MKCALENDAR in the home, at a path from a random UUID, with `displayname` and a component set of `VTODO` only |
| `taskEntries(credentials, list): List<TaskEntry>` | `href` and `etag` of every task, by a `calendar-query` REPORT with a VTODO filter that asks for `getetag` only |
| `fetchTasks(credentials, list, hrefs): List<TaskResource>` | `href`, `etag` and the iCalendar text, by `calendar-multiget` in batches of at most 50 |
| `putTask(credentials, href, ics, expected: Expected): WriteResult` | PUT; `Expected.New` sends `If-None-Match: *`, and `Expected.Version(etag)` sends `If-Match` |
| `deleteTask(credentials, href, etag): WriteResult` | DELETE with `If-Match` |

`TaskList` holds `href`, `name`, `color`, `ctag`, `syncToken` and `writable`, and `taskHref(uid)` gives the address of a new task in the list. `WriteResult` is `Written(etag)`, `Conflict`, `Gone` or `ReadOnly`. A PUT answered without an ETag yields `Written(null)`, and the next listing supplies it.

Nextcloud's sabre/dav checks preconditions before the method, so a PUT or DELETE with `If-Match` on a task that no longer exists also answers `412`, not `404`. After a `412` the client therefore asks for the task's ETag (PROPFIND depth 0): `404` means `Gone`, anything else `Conflict`. Nextcloud 31 also answers `404` to every write into a list shared read-only, even for a task the account can read (found by the manual check, task 3.2). After a `404` or `410` the client therefore asks for the account's privileges on the list (`current-user-privilege-set`, PROPFIND depth 0): readable without `write-content` means `ReadOnly`, anything else `Gone`. A `403`, which other servers send for a read-only list, also means `ReadOnly`. A sync built on the client thus never takes a refused write for a deletion (R2).

dav4jvm and Ktor exceptions map to `NextcloudError`:

- I/O failures map to `Unreachable`;
- 401 maps to `Unauthorized`;
- 503 maps to `Maintenance`;
- other HTTP failures map to `ServerError(code)`.

`TlsException` and certificate failures map as in `NextcloudHttp`, whose `IOException.toNextcloudError()` becomes public for this.

### D3 `VTodo`

`VTodo.parse(ics: String): VTodo?` parses with ical4j's `CalendarBuilder`. It returns `null` for text that is not iCalendar or holds no VTODO. When an object holds several VTODOs, for example recurrence overrides, the master is the one without `RECURRENCE-ID` (or the first, if all have one), and the others are kept and written back untouched.

Accessors read and replace single properties:

- `uid`, `summary`;
- `categories` as a list;
- `status`, one of `NEEDS-ACTION`, `IN-PROCESS`, `COMPLETED` and `CANCELLED`, as an enum with an `other` case;
- `completed` (`Instant`), `location`;
- `geo` (latitude and longitude);
- `created`, `lastModified`.

`VTodo.new(uid, summary)` creates the calendar with `PRODID:-//Kombu//Kombu//EN`, `VERSION:2.0` and the VTODO with `DTSTAMP` and `CREATED`.

Setting a value replaces only that property. A change also sets `LAST-MODIFIED` and `DTSTAMP` and raises `SEQUENCE` when present, as RFC 5545 asks. `toIcs()` writes through ical4j's `CalendarOutputter` without validation, because servers and other apps produce valid but unusual content, and Kombu must not refuse to write it back. ical4j writes some values in their canonical form, which means the same under RFC 5545: the parts of a recurrence rule in a fixed order, and quotes only around parameter values that need them. Everything else is written as read.

A completed task gets `STATUS:COMPLETED`, `COMPLETED` and `PERCENT-COMPLETE:100`, which Nextcloud Tasks and Tasks.org both read. Reopening removes `COMPLETED`, sets `NEEDS-ACTION` and `PERCENT-COMPLETE:0`.

### D4 `test-caldav-server`

`FakeCalDavServer` is a `mockwebserver3.Dispatcher`, like `FakeCookbookServer`. It holds:

- one principal and a calendar home;
- collections with name, color, component set, ctag and writability;
- objects with ETags that change on every write.

It answers the requests of D2 with Nextcloud's response shapes:

- `If-Match` and `If-None-Match` checks with 412, also for an `If-Match` on a missing object, as sabre/dav does;
- 404 for missing objects;
- 404 for every PUT and DELETE in a read-only collection, as Nextcloud 31 answers;
- for a PUT into a missing collection, the preconditions first, then 404.

Tests can change objects directly, as another client would, and inject failures (401, 500, dropped connection).

## Offline behaviour and failure modes

The client keeps no state, so offline it only reports `Unreachable`, and the next change decides how to retry. A failed write changes nothing on the server, and a conflict is reported rather than resolved. The client never retries a write by itself, because a retried PUT without `If-Match` could overwrite another client's change.

## Test strategy

**JVM, `caldav-client`** (JUnit 5 with `FakeCalDavServer`):

- discovery with own, shared read-only and event-only collections, and with none;
- creating a list;
- listing and fetching in batches;
- every write and delete case of the spec;
- error mapping for 401, 503, 500 and a dropped connection.

**`VTodo`:** round trips of fixtures that imitate tasks from Nextcloud Tasks, Tasks.org and Thunderbird, written for the tests and not taken from the household. They cover reminders (VALARM), priorities, recurrence overrides, X-properties and parameters. Each of them is written back unchanged except for the property Kombu set. There are also new tasks, and completing and reopening.

**Thresholds:** the pure module thresholds apply (90 % lines, 80 % branches). `test-caldav-server` is held to them like `test-cookbook-server`.

**Real server, manual:** a JVM check against a local Nextcloud 31 in Docker with a throwaway account:

- find lists, including one shared by a second account;
- create a list;
- create, read, change and delete a task;
- get a conflict for a stale ETag;
- open the task in the Nextcloud Tasks web app to see it is readable.

The device test with the APK comes with the sync change, which first uses the module in the app.

## Risks / Trade-offs

- **JitPack** builds dav4jvm from the tag itself. Pinning a release and restricting the repository to one group limits what it can deliver. Gradle dependency verification is not used in this project yet, and adding it is a separate decision.
- **ical4j on Android** is less used than on servers, so a class it needs could be missing. The device test of the sync change covers it before any user relies on it.
- **Nextcloud variations:** shared calendars and older Nextcloud versions differ in details, such as the path of shared collections and missing `calendar-color`. Discovery treats every property except `resourcetype` and the component set as optional.

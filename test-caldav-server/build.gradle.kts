// Test support only: a CalDAV server in memory for the tests of caldav-client and later the task sync
// (design D4 of caldav-client). Other modules may use it only through test configurations.
plugins { id("kombu.jvm.library") }

dependencies {
    // FakeCalDavServer is a mockwebserver3 Dispatcher.
    api(libs.okhttp.mockwebserver)

    testImplementation(libs.okhttp)
}

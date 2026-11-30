plugins { id("kombu.android.library") }

// The instrumented smoke test runs the task sync on a device (design D12 of task-sync).
android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    implementation(project(":data"))
    implementation(project(":cookbook-client"))
    implementation(project(":caldav-client"))
    // SyncScheduler takes a WorkManager in its public constructor.
    api(libs.androidx.work.runtime.ktx)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":test-cookbook-server"))
    testImplementation(project(":test-caldav-server"))
    // dav4jvm's XML pull parser on the JVM; Android has its own, so the APK leaves it out (design D1 of caldav-client).
    testRuntimeOnly(libs.xpp3)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.room.runtime)
    androidTestImplementation(project(":test-caldav-server"))
}

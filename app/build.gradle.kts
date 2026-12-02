import java.time.Duration

plugins {
    id("kombu.android.application")
    id("kombu.android.compose")
    id("kombu.kotlin.serialization")
}

// dav4jvm's XML pull parser xpp3 never ships: Android has org.xmlpull.v1 built in, and xpp3's license is not
// clearly GPL-compatible (design D1 of caldav-client).
configurations.configureEach { exclude(group = "org.ogce", module = "xpp3") }

dependencies {
    implementation(project(":sync"))
    implementation(project(":data"))
    implementation(project(":caldav-client"))
    // The recipe view scales ingredient lines (spec recipe-browsing, "Scaled servings").
    implementation(project(":ingredient-parser"))
    // Cooking mode finds timers in step text (spec cooking-mode, "Timers from step text").
    implementation(project(":duration-parser"))
    // The shopping list sorts and suggests items with the starter catalog (spec shopping-catalog).
    implementation(project(":shopping-catalog"))
    // Shared recipe text becomes a draft in the editor (spec recipe-import).
    implementation(project(":recipe-import"))
    // Release builds update themselves from the project's GitHub releases (spec app-updates).
    implementation(project(":release-client"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)

    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    // Screen and end-to-end tests run against an in-memory recipe database.
    testImplementation(libs.androidx.room.runtime)
    // The end-to-end conflict test (A3) syncs against a Cookbook in memory.
    testImplementation(project(":test-cookbook-server"))
}

// A hanging test fails the build instead of blocking it for hours.
tasks.withType<Test>().configureEach {
    timeout.set(Duration.ofMinutes(20))
}

plugins {
    id("kombu.jvm.library")
    id("kombu.kotlin.serialization")
}

dependencies {
    // OverpassClient takes the app's OkHttpClient in its public API.
    api(libs.okhttp)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp.coroutines)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}

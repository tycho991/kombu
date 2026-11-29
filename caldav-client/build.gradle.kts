plugins { id("kombu.jvm.library") }

dependencies {
    // Credentials, results and errors are shared with the Cookbook client.
    api(project(":nextcloud-auth"))
    // CalDAV over Ktor with Kombu's OkHttpClient as engine. xpp3, dav4jvm's XML pull parser, is not shipped: Android
    // has org.xmlpull.v1 built in, and xpp3's license is not clearly GPL-compatible (design D1).
    implementation(libs.dav4jvm) { exclude(group = "org.ogce", module = "xpp3") }
    implementation(libs.ktor.client.okhttp)
    api(libs.ical4j)
    compileOnly(libs.xpp3)

    testImplementation(project(":test-caldav-server"))
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.xpp3)
}

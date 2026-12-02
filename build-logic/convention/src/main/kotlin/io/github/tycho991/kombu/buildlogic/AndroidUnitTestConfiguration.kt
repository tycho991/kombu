package io.github.tycho991.kombu.buildlogic

import org.gradle.api.Project
import org.gradle.api.tasks.ClasspathNormalizer
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import java.time.Duration

/**
 * JVM flags Robolectric needs on JDK 17+ to emulate the file descriptors of current Android
 * versions (it reaches into `jdk.internal.access` and `java.io`).
 */
private val ROBOLECTRIC_JVM_ARGS =
    listOf(
        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
    )

/** How long a module's tests may run, so that a hanging test fails the build instead of blocking it for hours. */
internal val TEST_TIMEOUT: Duration = Duration.ofMinutes(20)

/** The Android runtime jars of the SDK levels the tests run on, from the version catalog. */
private val ROBOLECTRIC_RUNTIME = listOf("robolectric-android-all-36", "robolectric-android-all-37")

/**
 * JVM unit tests of Android modules, including Robolectric UI tests (design D11).
 *
 * Robolectric's Android runtime jars are resolved by Gradle, cached with all other dependencies and copied into
 * `build/robolectric-runtime`; the tests run Robolectric offline against that directory, so they download nothing
 * while they run (design D1 of ci-stability). A Robolectric update that needs other jars fails the tests with
 * Robolectric's offline message naming the expected jar.
 */
internal fun Project.configureAndroidUnitTests() {
    // One configuration per jar: they are versions of the same module, and one configuration would keep only the
    // newest.
    val runtimes =
        ROBOLECTRIC_RUNTIME.map { alias ->
            configurations.create("robolectricRuntime-$alias") {
                isTransitive = false
                isCanBeConsumed = false
            }.also { dependencies.add(it.name, libs.library(alias)) }
        }
    val directory = layout.buildDirectory.dir("robolectric-runtime")
    val prepare =
        tasks.register<Sync>("prepareRobolectricRuntime") {
            from(runtimes)
            into(directory)
        }
    val path = directory.get().asFile.absolutePath
    tasks.withType<Test>().configureEach {
        jvmArgs(ROBOLECTRIC_JVM_ARGS)
        timeout.set(TEST_TIMEOUT)
        dependsOn(prepare)
        inputs.files(prepare).withPropertyName("robolectricRuntime").withNormalizer(ClasspathNormalizer::class.java)
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", path)
    }
}

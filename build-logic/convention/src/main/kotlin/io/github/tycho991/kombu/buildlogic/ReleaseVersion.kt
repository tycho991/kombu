package io.github.tycho991.kombu.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project

/** Gradle property with the release version, set by the release workflow from the tag (design D1 of app-updates). */
internal const val VERSION_PROPERTY = "kombu.version"

/** Gradle property with the GitHub repository the updater looks in, `owner/name`. */
internal const val UPDATE_REPOSITORY_PROPERTY = "kombu.updateRepository"

/** Gradle property with the GitHub repository reports go to, `owner/name` (design D11 of in-app-bug-reporter). */
internal const val REPORT_REPOSITORY_PROPERTY = "kombu.reportRepository"

/** Gradle property with the client ID of the GitHub App that signs in for reports. */
internal const val REPORT_CLIENT_ID_PROPERTY = "kombu.reportClientId"

private const val DEV_VERSION_NAME = "0.0.0-dev"
private const val DEV_VERSION_CODE = 1
private const val STABLE_SUFFIX = 99
private const val PART_LIMIT = 100
private const val MAJOR_FACTOR = 10_000
private const val MINOR_FACTOR = 100
private val VERSION = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d?)\.(0|[1-9]\d?)(?:-dev\.([1-9]|[1-8]\d|9[0-8]))?""")

/**
 * The version code of [version] (spec build-system, "Version from the release tag"):
 * `(10000·major + 100·minor + patch)·100 + s`, where s is the dev number or 99 for a stable version. The
 * `release-client` module uses the same formula, and its tests pin the same examples.
 */
internal fun releaseVersionCode(version: String): Int {
    val match = VERSION.matchEntire(version) ?: invalid(
        "$VERSION_PROPERTY=$version is not a release version. Expected <major>.<minor>.<patch> or " +
            "<major>.<minor>.<patch>-dev.<n>, with minor and patch below $PART_LIMIT and n from 1 to 98.",
    )
    val parts = match.groupValues.drop(1).map(String::toLongOrNull)
    val number = parts[0]!! * MAJOR_FACTOR + parts[1]!! * MINOR_FACTOR + parts[2]!!
    val code = number * PART_LIMIT + (parts[3] ?: STABLE_SUFFIX.toLong())
    return when {
        number < MINOR_FACTOR -> invalid("$VERSION_PROPERTY=$version: releases start at 0.1.0.")
        code > Int.MAX_VALUE -> invalid("$VERSION_PROPERTY=$version is too high for a version code.")
        else -> code.toInt()
    }
}

private fun invalid(message: String): Nothing = throw GradleException(message)

/** Whether the bug reporter is built in: only with both a repository and a client ID (design D11). */
internal fun reporterEnabled(repository: String?, clientId: String?): Boolean =
    !repository.isNullOrBlank() && !clientId.isNullOrBlank()

/**
 * Sets the version from [VERSION_PROPERTY], or the development version without it, and the build config fields of
 * the updater (design D1 and D4 of app-updates) and of the bug reporter (design D11 of in-app-bug-reporter). Debug
 * builds have no updater, but do have the reporter, so that it can be tested without a release.
 */
internal fun Project.configureReleaseVersion(android: ApplicationExtension) {
    val version = providers.gradleProperty(VERSION_PROPERTY).orNull
    val repository = providers.gradleProperty(UPDATE_REPOSITORY_PROPERTY).orNull
        ?: throw GradleException("$UPDATE_REPOSITORY_PROPERTY is missing from gradle.properties.")
    val reportRepository = providers.gradleProperty(REPORT_REPOSITORY_PROPERTY).orNull?.trim().orEmpty()
    val reportClientId = providers.gradleProperty(REPORT_CLIENT_ID_PROPERTY).orNull?.trim().orEmpty()
    android.buildFeatures.buildConfig = true
    android.defaultConfig {
        versionName = version ?: DEV_VERSION_NAME
        versionCode = version?.let(::releaseVersionCode) ?: DEV_VERSION_CODE
        buildConfigField("String", "UPDATE_REPOSITORY", "\"$repository\"")
        buildConfigField("String", "REPORT_REPOSITORY", "\"$reportRepository\"")
        buildConfigField("String", "REPORT_CLIENT_ID", "\"$reportClientId\"")
        buildConfigField("boolean", "REPORTER", reporterEnabled(reportRepository, reportClientId).toString())
    }
    android.buildTypes {
        getByName("debug") { buildConfigField("boolean", "UPDATER", "false") }
        getByName("release") { buildConfigField("boolean", "UPDATER", "true") }
    }
}

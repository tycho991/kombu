pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        // dav4jvm is published only through JitPack; JitPack may deliver nothing else (design D1 of caldav-client).
        exclusiveContent {
            forRepository { maven("https://jitpack.io") { name = "JitPack" } }
            filter { includeGroup("com.github.bitfireAT") }
        }
    }
}

rootProject.name = "kombu"

// Pure Kotlin/JVM modules (no Android dependency)
include(":ingredient-parser")
include(":duration-parser")
include(":recipe-import")
include(":cookbook-client")
include(":nextcloud-auth")
include(":caldav-client")
include(":shopping-catalog")
include(":chores")
include(":release-client")
include(":osm-client")
include(":bug-report")
include(":github-client")

// Test support (pure Kotlin/JVM, used only by tests)
include(":test-cookbook-server")
include(":test-caldav-server")

// Android modules
include(":data")
include(":sync")

// Build tooling (custom static-analysis rules)
include(":detekt-rules")
include(":lint-rules")

// App
include(":app")

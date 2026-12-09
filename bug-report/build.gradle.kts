plugins {
    id("kombu.jvm.library")
    id("kombu.kotlin.serialization")
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
}

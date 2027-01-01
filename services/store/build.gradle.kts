import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.kotlin.plugin.serialization)
}

android {

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.store"
}

dependencies {
    testImplementation(libs.bundles.tests)
    // Use real JSON in JVM tests instead of the Android SDK mockable stubs.
    testImplementation("org.json:json:20261213")
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(project(":core:ktx"))
    // SecretBox (Keystore encryption) for the GitHub token; services:comms depends only on core modules
    implementation(project(":services:comms"))
    implementation(project(":core:base"))
    implementation(project(":core:crashreporter"))
}

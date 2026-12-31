import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
}

android {
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.services.health"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(project(":core:base"))
    implementation(project(":core:permissions"))
    implementation(libs.androidx.activity)

    // Health Connect infra extracted from :app:ui (stages 1-4 of
    // docs/dev-notes/app-ui-split-plan.md); usages live here now.
    implementation(libs.androidx.health.connect.client)
    implementation(libs.androidx.work)
    testImplementation(libs.bundles.tests)
    testImplementation("org.json:json:20261213")
}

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

    // Health Connect infra extracted from :app:ui (stages 1-3 of
    // docs/dev-notes/app-ui-split-plan.md). Still transitional api():
    // FitHealthHub/FitHealthSharing/FitWeeklyWorkouts usages remain in
    // :app:ui, blocked on the Fit journal repository types.
    api(libs.androidx.health.connect.client)
}

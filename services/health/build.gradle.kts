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

    // Health Connect infra extracted from :app:ui in stage 1 of
    // docs/dev-notes/app-ui-split-plan.md. Transitional api() declaration:
    // usages still live in :app:ui, so consumers keep the same compile
    // classpath until the code moves here.
    api(libs.androidx.health.connect.client)
}

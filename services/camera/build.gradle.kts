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
    namespace = "de.mm20.launcher2.services.camera"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(project(":core:base"))

    // CameraX infra extracted from :app:ui in stage 1 of
    // docs/dev-notes/app-ui-split-plan.md. Transitional api() declarations:
    // usages still live in :app:ui, so consumers keep the same compile
    // classpath until the code moves here.
    api(libs.androidx.camera.core)
    api(libs.androidx.camera.camera2)
    api(libs.androidx.camera.lifecycle)
    api(libs.androidx.camera.view)
    api(libs.androidx.camera.video)
    api(libs.androidx.camera.extensions)
}

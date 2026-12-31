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
    implementation(project(":core:i18n"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.zxing.core)
    implementation(libs.androidx.media3.common)
    implementation(libs.litert.camera)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.transformer)
    testImplementation(libs.bundles.tests)

    // CameraX infra extracted from :app:ui in stages 1-4 of
    // docs/dev-notes/app-ui-split-plan.md; the capture engine lives here.
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.video)
    implementation(libs.androidx.camera.extensions)
}

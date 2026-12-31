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
    namespace = "de.mm20.launcher2.services.speech"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(project(":core:base"))

    // Speech/OCR infra extracted from :app:ui (docs/dev-notes/app-ui-split-plan.md).
    // Vosk/JNA usages moved here in stage 2, so they are implementation();
    // Tesseract is still used from :app:ui (DocumentScanEngine) and stays
    // a transitional api() until the OCR code moves.
    implementation(libs.vosk.android)
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    api(libs.tesseract4android)
}

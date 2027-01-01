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
    testImplementation(libs.bundles.tests)
    implementation(libs.bundles.kotlin)
    implementation(project(":core:base"))

    // Speech/OCR infra extracted from :app:ui (docs/dev-notes/app-ui-split-plan.md).
    // Vosk/JNA and Tesseract usages moved here in stage 2
    // (OfflineSpeechEngine, DocumentScanEngine), so implementation().
    implementation(libs.vosk.android)
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    implementation(libs.tesseract4android)
    implementation(libs.androidx.exifinterface)
}

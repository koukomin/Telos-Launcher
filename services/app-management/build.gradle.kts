import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.kotlin.plugin.serialization)
}

android {
    buildFeatures { aidl = true }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    packaging {
        jniLibs.useLegacyPackaging = true
        // Exercise the real ARM64 Shizuku libraries through native translation in
        // the API 35 Google APIs emulator. An x86 library from a test dependency
        // would otherwise cause Android to choose x86 for the whole test process.
        if (providers.gradleProperty("telos.pairingTestArm64").orNull == "true") {
            jniLibs.excludes += setOf("**/x86/**", "**/x86_64/**", "**/armeabi-v7a/**")
        }
        resources.merges += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
        resources.excludes += setOf("META-INF/versions/**", "META-INF/DEPENDENCIES", "META-INF/INDEX.LIST")
    }
    namespace = "de.mm20.launcher2.appmanagement"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work)
    implementation(libs.androidx.exifinterface)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.hiddenapibypass)
    implementation("org.bouncycastle:bcpkix-jdk18on:${libs.versions.bouncycastle.get()}")

    implementation(project(":core:ktx"))
    implementation(project(":core:base"))
    implementation(project(":core:i18n"))
    implementation(project(":core:preferences"))
    implementation(project(":services:freeze"))
    implementation(project(":libs:shizuku-next"))
    testImplementation(libs.bundles.tests)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
}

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
    namespace = "de.mm20.launcher2.badges"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(project(":core:ktx"))
    implementation(project(":data:applications"))
    implementation(project(":data:appshortcuts"))
    implementation(project(":data:notifications"))
    implementation(project(":core:preferences"))
    implementation(project(":core:profiles"))
    implementation(project(":core:base"))
    implementation(project(":data:files"))
    implementation(project(":data:searchable"))
    implementation(project(":services:app-management"))
}
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
}

android {
    buildFeatures {
        buildConfig = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.crashreporter"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.appcompat)


    implementation(project(":core:base"))
}
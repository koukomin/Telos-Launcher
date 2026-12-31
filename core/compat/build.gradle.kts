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
    namespace = "de.mm20.launcher2.compat"
}

dependencies {

    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)

    // System-bridge infra behind ShizukuBridge (stage 3 of
    // docs/dev-notes/app-ui-split-plan.md); consumers use the bridge,
    // so these stay implementation details of this module.
    implementation(libs.shizuku.api)
    implementation(libs.hiddenapibypass)
}
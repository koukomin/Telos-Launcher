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

    // System-bridge infra extracted from :app:ui in stage 1 of
    // docs/dev-notes/app-ui-split-plan.md. Transitional api() declarations:
    // usages still live in :app:ui, so consumers keep the same compile
    // classpath until the code moves here.
    api(libs.shizuku.api)
    api(libs.hiddenapibypass)
}
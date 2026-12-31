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
    namespace = "de.mm20.launcher2.currencies"
}

dependencies {

    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.work)

    implementation(libs.bundles.ktor)

    implementation(project(":core:ktx"))
    implementation(project(":core:i18n"))
    implementation(project(":data:database"))
    implementation(project(":core:crashreporter"))
}
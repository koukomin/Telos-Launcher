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
    namespace = "de.mm20.launcher2.searchactions"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)

    implementation(libs.koin.android)
    implementation(libs.jsoup)
    implementation(libs.bundles.ktor)
    implementation(libs.coil.core)

    implementation(project(":core:base"))
    implementation(project(":core:i18n"))
    implementation(project(":core:profiles"))
    implementation(project(":data:database"))
    implementation(project(":core:ktx"))
    implementation(project(":core:preferences"))
    implementation(project(":core:crashreporter"))

}
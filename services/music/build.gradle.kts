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
    namespace = "de.mm20.launcher2.music"
}

dependencies {
    implementation(libs.bundles.kotlin)
    testImplementation(libs.bundles.tests)
    implementation(libs.androidx.core)

    implementation(libs.koin.android)
    implementation(libs.coil.core)

    implementation(project(":core:ktx"))
    implementation(project(":core:i18n"))
    implementation(project(":core:preferences"))
    implementation(project(":data:notifications"))
    implementation(project(":core:crashreporter"))

}
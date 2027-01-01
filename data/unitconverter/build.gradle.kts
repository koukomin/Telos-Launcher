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
    namespace = "de.mm20.launcher2.unitconverter"
}

dependencies {
    testImplementation(libs.bundles.tests)
    implementation(libs.bundles.kotlin)

    implementation(libs.androidx.core)

    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(project(":core:preferences"))
    implementation(project(":data:currencies"))
    implementation(project(":core:base"))
    implementation(project(":core:i18n"))

}
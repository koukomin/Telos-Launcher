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
    namespace = "de.mm20.launcher2.i18n"
}

dependencies {
    implementation(libs.kotlin.stdlib)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)

}
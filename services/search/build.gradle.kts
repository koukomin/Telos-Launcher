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
    namespace = "de.mm20.launcher2.search"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)

    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(libs.jsoup)
    implementation(libs.coil.core)
    implementation(libs.zxing.core)

    implementation(project(":data:calculator"))
    implementation(project(":data:unitconverter"))
    implementation(project(":data:customattrs"))
    implementation(project(":data:search-actions"))

    implementation(project(":core:base"))
    implementation(project(":core:i18n"))
    implementation(project(":core:preferences"))
    implementation(project(":core:profiles"))
    implementation(project(":core:crashreporter"))
    implementation(project(":core:ktx"))
}
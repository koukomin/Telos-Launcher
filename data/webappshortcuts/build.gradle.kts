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
    namespace = "de.mm20.launcher2.webappshortcuts"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.browser)

    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.bundles.ktor)
    implementation(libs.jsoup)

    implementation(libs.koin.android)

    implementation(libs.coil.core)

    implementation(project(":core:base"))
    implementation(project(":core:ktx"))
    implementation(project(":core:preferences"))
    implementation(project(":data:searchable"))

}

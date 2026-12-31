import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.plugin.serialization)
}

android {

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    // Mail and Activation carry matching-named notices. Full upstream licenses ship as app assets.
    packaging.resources.pickFirsts += setOf("META-INF/NOTICE.md", "META-INF/LICENSE.md")
    namespace = "de.mm20.launcher2.data.comms"
}

dependencies {
    implementation(libs.bundles.kotlin)
    testImplementation(libs.bundles.tests)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(project(":core:ktx"))
    implementation(project(":core:base"))
    implementation(project(":core:crashreporter"))
    implementation(project(":core:permissions"))
    implementation(project(":services:comms"))

    implementation(libs.androidx.room)
    implementation(libs.androidx.roomruntime)
    ksp(libs.androidx.roomcompiler)
    implementation(libs.sqlcipher.android)

    implementation(libs.bundles.ktor)
}

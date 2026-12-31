import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.kotlin.plugin.serialization)
}

android {

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.network"

}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.koin.android)
    implementation(libs.androidx.work)
    implementation(libs.okhttp)
    implementation(libs.shizuku.api)
    implementation("info.guardianproject:tor-android:0.4.9.18.1")

    // The Go network engine of Rethink DNS (MPL-2.0), used unmodified from Maven Central.
    // It is published as an AAR but its POM says "jar", hence the explicit @aar.
    // Keep the Rethink-compatible engine until the Gostr and listener migration is validated.
    api("com.celzero:firestack:${libs.versions.firestack.get()}@aar")

    implementation(project(":core:ktx"))
    implementation(project(":core:i18n"))
    implementation(project(":core:base"))

    testImplementation(libs.bundles.tests)
}

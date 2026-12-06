import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.plugin.serialization)
    testImplementation(libs.bundles.tests)
}

android {
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            testImplementation(libs.bundles.tests)
}
        testImplementation(libs.bundles.tests)
}

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        testImplementation(libs.bundles.tests)
}


    buildTypes {
        release {
            proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
            )
            testImplementation(libs.bundles.tests)
}
        testImplementation(libs.bundles.tests)
}

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        testImplementation(libs.bundles.tests)
}

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
            testImplementation(libs.bundles.tests)
}
        testImplementation(libs.bundles.tests)
}
    namespace = "de.mm20.launcher2.contextprofiles"
    testImplementation(libs.bundles.tests)
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.koin.android)

    implementation(project(":core:ktx"))
    implementation(project(":core:base"))
    implementation(project(":core:preferences"))
    implementation(project(":core:crashreporter"))
    implementation(project(":core:permissions"))
    implementation(project(":data:searchable"))
    implementation(project(":services:network"))
    testImplementation(libs.bundles.tests)
}

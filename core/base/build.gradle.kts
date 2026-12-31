import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.kotlin.plugin.serialization)
}

android {

    buildTypes {
        create("nightly") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.base"
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.bundles.kotlin)

    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.datastore)

    implementation(libs.koin.android)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.uigraphics)
    implementation(libs.androidx.compose.runtime)

    implementation(libs.stringsimilarity)
    implementation(libs.zip4j)

    implementation(project(":core:ktx"))
    implementation(project(":core:i18n"))
    implementation(project(":libs:material-color-utilities"))
    api(project(":core:shared"))

    testImplementation(libs.bundles.tests)
    testImplementation(libs.robolectric)
}

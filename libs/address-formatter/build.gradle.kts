import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
}

android {

    buildTypes {
        release {
            consumerProguardFiles("proguard-rules.pro")
        }
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.addressformatter"
}

dependencies {
    implementation(libs.androidx.annotation)
    implementation(libs.bundles.kotlin)
    implementation(libs.jackson.core)
    implementation(libs.jackson.dataformat.yaml)
    implementation(libs.mustache.compiler)
}

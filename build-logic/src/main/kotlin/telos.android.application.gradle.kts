import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("com.android.application")
}

val androidVersions = extensions.getByType<VersionCatalogsExtension>().named("libs")

android {
    compileSdk {
        version = release(androidVersions.findVersion("compileSdk").get().requiredVersion.toInt()) {
            minorApiLevel = androidVersions.findVersion("compileSdkMinor").get().requiredVersion.toInt()
        }
    }

    defaultConfig {
        minSdk = androidVersions.findVersion("minSdk").get().requiredVersion.toInt()
        targetSdk = androidVersions.findVersion("targetSdk").get().requiredVersion.toInt()
    }

    buildTypes {
        release {
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // AGP built-in Kotlin inherits the Java target from compileOptions.

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = false
    }
}

import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("com.android.library")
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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

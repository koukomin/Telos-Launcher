plugins {
    id("telos.android.library")
}

// Compose variant of the library convention: same "variant" flavors as
// :app:app, Compose build feature, and JVM 21. The Kotlin Compose compiler
// plugin itself stays declared by the consuming module (alias in its
// plugins block) so its type-safe accessors keep working.
android {
    flavorDimensions += "variant"
    productFlavors {
        create("default") { dimension = "variant" }
        create("fdroid") { dimension = "variant" }
    }

    buildFeatures {
        compose = true
    }

    // Extracted feature instrumentation APKs package the shared JavaMail and
    // Bouncy Castle dependency graph. Preserve all corresponding license and
    // notice text instead of dropping a duplicate resource or picking one copy.
    packaging {
        resources.merges.add("META-INF/LICENSE.md")
        resources.merges.add("META-INF/NOTICE.md")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // AGP built-in Kotlin inherits the Java target from compileOptions.
}

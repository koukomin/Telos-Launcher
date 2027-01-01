plugins {
    id("telos.android.library.compose")
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.kotlin.plugin.compose)
    alias(libs.plugins.roborazzi)
}

android {

    packaging {
        // The standalone library test APK includes both existing JavaMail jars. Preserve
        // their duplicate notices together rather than dropping license text to package it.
        resources.merges.add("META-INF/LICENSE.md")
        resources.merges.add("META-INF/NOTICE.md")
        resources.excludes.add("META-INF/DEPENDENCIES")
        resources.excludes.add("META-INF/INDEX.LIST")
        // The device driver packages the same full client graph as the launcher APK.
        resources.excludes.add("google/protobuf/**")
    }

    defaultConfig {
        missingDimensionStrategy("distribution", "fdroid")

        signingConfig = signingConfigs.getByName("debug")
    }

    // Flavors (default/fdroid) come from telos.android.library.compose.

    buildTypes {
        create("nightly") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }

    kotlin {
        compilerOptions {
            optIn.add("androidx.compose.ui.ExperimentalComposeUiApi")
            optIn.add("androidx.compose.foundation.ExperimentalFoundationApi")
            optIn.add("androidx.compose.ui.text.ExperimentalTextApi")
            optIn.add("androidx.compose.ui.unit.ExperimentalUnitApi")
            optIn.add("androidx.compose.foundation.layout.ExperimentalLayoutApi")
            optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
            optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
            optIn.add("androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi")
            optIn.add("androidx.compose.animation.ExperimentalAnimationApi")
            optIn.add("androidx.compose.animation.ExperimentalSharedTransitionApi")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        aidl = true
    }

    lint {
        abortOnError = false
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    namespace = "de.mm20.launcher2.ui"
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
}


dependencies {
    implementation(project(":feature:ui-common"))
    implementation(project(":feature:calculator"))
    implementation(project(":feature:notes"))
    implementation(project(":feature:weather"))
    implementation(project(":feature:camera"))
    implementation(project(":feature:fit"))
    implementation(project(":feature:files"))
    implementation(project(":feature:sync"))
    implementation(project(":feature:keyboard"))
    implementation(project(":feature:downloads"))
    implementation(project(":feature:store"))
    implementation(project(":feature:network"))
    implementation(project(":feature:desktopmode"))
    implementation(project(":feature:system"))
    implementation(project(":feature:games"))
    implementation(project(":feature:media-akou"))
    implementation(project(":feature:media-music"))
    implementation(project(":feature:media-photos"))
    implementation(project(":feature:media-trim"))
    implementation(project(":feature:media-tv"))
    implementation(project(":feature:media-youtube"))
    implementation(project(":feature:media-docs"))
    implementation(project(":feature:media-hub"))
    implementation(project(":feature:media-video"))
    implementation(project(":feature:comms"))
    implementation(project(":libs:appops-next"))
    // Speech/OCR infra is declared behind :services:speech.
    implementation(project(":services:speech"))
    // CameraX infra is declared behind :services:camera.
    implementation(project(":services:camera"))
    // The shell’s flashlight optical Morse decoder also uses CameraX directly.
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.lifecycle)
    // Health Connect infra is declared behind :services:health.
    implementation(project(":services:health"))

    implementation(libs.bundles.kotlin)

    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundationlayout)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.uitooling)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.animationgraphics)
    implementation(libs.androidx.constraintlayout.compose)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.compose.material3adaptive.navigation3)

    implementation(libs.markdown)

    implementation(libs.androidx.core)
    implementation(libs.androidx.activitycompose)
    implementation(libs.bundles.androidx.lifecycle)

    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.emojipicker)

    implementation(libs.androidx.lifecycle.viewmodelcompose)
    implementation(libs.androidx.lifecycle.runtimecompose)

    implementation(libs.koin.android)
    implementation(libs.koin.androidxcompose)

    implementation(libs.coil.core)
    // Telos Files infra (network/cloud storage, archives) is declared
    // behind :services:files; see docs/dev-notes/app-ui-split-plan.md.
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.zxing.core)

    implementation(libs.smartspacer) {
        exclude(group = "com.github.skydoves", module = "balloon")
    }

    implementation(project(":libs:material-color-utilities"))

    implementation(project(":core:base"))
    implementation(project(":ui-kmp"))
    // Shizuku/HiddenApiBypass are declared behind :core:compat.
    implementation(project(":core:i18n"))
    implementation(project(":core:compat"))
    implementation(project(":core:ktx"))
    implementation(project(":core:profiles"))
    implementation(project(":services:icons"))
    implementation(project(":services:music"))
    implementation(project(":services:tags"))
    implementation(project(":data:weather"))
    implementation(project(":data:calendar"))
    implementation(project(":services:search"))
    implementation(project(":core:preferences"))
    implementation(project(":data:applications"))
    implementation(project(":data:appshortcuts"))
    implementation(project(":data:calculator"))
    implementation(project(":data:files"))
    implementation(project(":services:files"))
    implementation(project(":data:widgets"))
    implementation(project(":data:searchable"))
    implementation(project(":data:themes"))
    implementation(project(":data:wikipedia"))
    implementation(project(":services:badges"))
    implementation(project(":core:crashreporter"))
    implementation(project(":data:notifications"))
    implementation(project(":data:contacts"))
    implementation(project(":data:locations"))
    implementation(project(":core:permissions"))
    implementation(project(":data:websites"))
    implementation(project(":data:webappshortcuts"))
    implementation(project(":data:unitconverter"))
    implementation(project(":libs:nextcloud"))
    implementation(project(":libs:owncloud"))
    implementation(project(":services:accounts"))
    implementation(project(":services:plugins"))
    implementation(project(":services:backup"))
    implementation(project(":data:search-actions"))
    implementation(project(":services:global-actions"))
    implementation(project(":services:widgets"))
    implementation(project(":services:favorites"))
    implementation(project(":services:feed"))
    implementation(project(":services:freeze"))
    implementation(project(":services:wallpapers"))
    implementation(project(":services:context-profiles"))
    implementation(project(":services:desktop-mode"))
    implementation(project(":services:applock"))
    implementation(project(":services:app-management"))
    implementation(project(":services:store"))
    implementation(project(":data:store"))
    implementation(project(":services:comms"))
    implementation(project(":services:downloads"))
    implementation(project(":services:network"))
    implementation(libs.androidx.work)
    implementation(libs.tweetnacl)

    implementation(libs.androidx.biometric)
    implementation(project(":core:devicepose"))

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.hls)
    implementation(libs.androidx.media3.dash)
    implementation(libs.androidx.media3.rtsp)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.litert.camera)
    implementation(libs.androidx.exifinterface)
    implementation(libs.guava.android)

    androidTestImplementation(libs.androidx.compose.uitestjunit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.pdfbox.android)
    implementation(project(":data:database"))
    debugImplementation(libs.androidx.compose.uitestmanifest)
    // Compact offline Unicode romanization; works on minSdk 26 without ICU API 29.
    implementation("com.anyascii:anyascii:0.3.3")
    testImplementation(libs.bundles.tests)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.uitestjunit4)
    testImplementation("org.json:json:20261213")
    
    implementation(project(":services:keepasstl"))
    implementation(project(path = ":libs:kotpass", configuration = "shadow"))
}
// Bouncy Castle comes in with several versions (sshj, other libraries); the parts must match or the classes are duplicated
configurations.all {
    // pdfbox-android brings the jdk15to18 builds of Bouncy Castle, sshj the jdk18on builds: same classes twice
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
    resolutionStrategy.eachDependency {
        if (requested.group == "org.bouncycastle") useVersion(libs.versions.bouncycastle.get())
    }
    implementation(project(":feature:appearance"))
    implementation(project(":feature:applock"))
    implementation(project(":feature:locale"))
    implementation(project(":feature:integrations"))
}

// Roborazzi: baselines live in the repo (src/test/screenshots), not build/.
roborazzi {
    outputDir.set(file("src/test/screenshots"))
    compare {
        outputDir.set(layout.buildDirectory.dir("outputs/roborazzi-compare"))
    }
}

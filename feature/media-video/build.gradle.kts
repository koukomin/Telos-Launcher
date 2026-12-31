plugins {
    id("telos.android.library.compose")
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.kotlin.plugin.compose)
}

android {
    namespace = "de.mm20.launcher2.feature.mediavideo"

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
}

dependencies {
implementation(project(":feature:ui-common"))
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundationlayout)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activitycompose)
    implementation(libs.bundles.androidx.lifecycle)
    implementation(libs.koin.android)
    implementation(libs.koin.androidxcompose)
    implementation(libs.coil.core)
    implementation(libs.coil.compose)
    implementation(project(":core:base"))
    implementation(project(":core:i18n"))
    implementation(project(":core:preferences"))
    implementation(project(":services:comms"))
    implementation(project(":feature:media-music"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.hls)
    implementation(libs.androidx.media3.dash)
    implementation(libs.androidx.media3.rtsp)
    implementation(libs.guava.android)
    implementation(project(":services:applock"))
    implementation(project(":services:downloads"))
    implementation(project(":feature:downloads"))
    testImplementation(libs.bundles.tests)
    testImplementation(libs.robolectric)
    testImplementation("org.json:json:20261213")
    androidTestImplementation(libs.androidx.compose.uitestjunit4)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.uitestmanifest)
}

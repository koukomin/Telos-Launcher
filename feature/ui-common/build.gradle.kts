plugins {
    id("telos.android.library.compose")
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.kotlin.plugin.compose)
}

android {
    namespace = "de.mm20.launcher2.feature.uicommon"

    buildFeatures { aidl = true }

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
    implementation(libs.androidx.compose.uitooling)
    implementation(libs.bundles.kotlin)

    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundationlayout)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.animationgraphics)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activitycompose)
    implementation(libs.bundles.androidx.lifecycle)
    implementation(libs.koin.android)
    implementation(libs.koin.androidxcompose)
    implementation(libs.zxing.core)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.emojipicker)
    implementation(libs.androidx.constraintlayout.compose)
    implementation(libs.markdown)
    implementation(libs.coil.core)
    implementation(libs.coil.compose)

    implementation(libs.androidx.biometric)
    implementation(project(":core:crashreporter"))
    implementation(project(":data:widgets"))
    implementation(project(":ui-kmp"))
    implementation(project(":core:base"))
    implementation(project(":core:i18n"))
    implementation(project(":core:ktx"))
    implementation(project(":core:preferences"))
    implementation(project(":data:themes"))
    implementation(project(":services:icons"))
    implementation(project(":services:wallpapers"))
    implementation(project(":services:comms"))
    implementation(project(":services:applock"))
    implementation(project(":core:permissions"))
    implementation(project(":libs:material-color-utilities"))
    implementation(project(":data:weather"))
    implementation(project(":services:files"))
    implementation(project(":services:downloads"))
    implementation(project(":services:search"))
    implementation(project(":core:compat"))
    implementation(project(":services:badges"))

    testImplementation(libs.bundles.tests)
    testImplementation(libs.robolectric)
    debugImplementation(libs.androidx.compose.uitestmanifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.compose.uitestjunit4)
    testImplementation("org.json:json:20261213")
    implementation(project(":services:plugins"))
    implementation(project(":services:backup"))
    implementation(project(":plugins:sdk"))
    implementation(project(":data:unitconverter"))
    implementation(project(":data:search-actions"))
}

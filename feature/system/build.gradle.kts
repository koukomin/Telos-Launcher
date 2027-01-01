plugins {
    id("telos.android.library.compose")
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.kotlin.plugin.compose)
}

android {
    buildFeatures {
        buildConfig = true
    }

    namespace = "de.mm20.launcher2.feature.system"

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
    implementation(project(":feature:network"))
    implementation(project(":feature:store"))
    implementation(project(":libs:appops-next"))
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundationlayout)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activitycompose)
    implementation(libs.bundles.androidx.lifecycle)
    implementation(libs.koin.android)
    implementation(libs.koin.androidxcompose)
    implementation(libs.androidx.work)
    implementation(libs.androidx.biometric)
    implementation(libs.shizuku.api)
    implementation(project(":core:base"))
    implementation(project(":core:compat"))
    implementation(project(":core:i18n"))
    implementation(project(":core:ktx"))
    implementation(project(":core:preferences"))
    implementation(project(":core:permissions"))
    implementation(project(":core:profiles"))
    implementation(project(":data:store"))
    implementation(project(":data:applications"))
    implementation(project(":services:app-management"))
    implementation(project(":services:applock"))
    implementation(project(":services:comms"))
    implementation(project(":services:freeze"))
    implementation(project(":services:icons"))
    implementation(project(":services:network"))
    implementation(project(":core:permissions"))
    implementation(project(":services:search"))
    testImplementation(libs.bundles.tests)
    testImplementation(libs.robolectric)
    testImplementation("org.json:json:20261213")
    androidTestImplementation(libs.androidx.compose.uitestjunit4)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.uitestmanifest)
    implementation(project(":data:weather"))
    implementation(project(":data:searchable"))
    implementation(project(":data:customattrs"))
    implementation(project(":core:crashreporter"))
    implementation(libs.coil.core)
    implementation(libs.coil.compose)
    implementation(libs.androidx.browser)
}

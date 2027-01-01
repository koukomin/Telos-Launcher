import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
}

android {
    // Same "variant" flavors as :app:ui so the default-only libarchive
    // dependency keeps its flavor split behind this boundary.
    flavorDimensions += "variant"
    productFlavors {
        create("default") { dimension = "variant" }
        create("fdroid") { dimension = "variant" }
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.services.files"
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(project(":core:base"))
    implementation(project(":data:files"))
    // Fs/RootShell/ShizukuShell moved here from :app:ui (stage 4).
    implementation(project(":core:compat"))
    implementation(project(":core:ktx"))
    implementation(project(":core:i18n"))
    // RemoteModel encrypts saved connection secrets with SecretBox.
    implementation(project(":services:comms"))

    // Telos Files infra (network/cloud storage, archives), extracted from
    // :app:ui in stages 1-4 of docs/dev-notes/app-ui-split-plan.md. The
    // usages live here now, so these are implementation() details.
    implementation(libs.okhttp)
    implementation(libs.sshj)
    implementation(libs.smbj)
    implementation(libs.commons.net)
    implementation(libs.commons.compress)
    // optional dependency of commons-compress, needed for .xz, .tar.xz and the LZMA/LZMA2 of 7z archives
    implementation(libs.tukaani.xz)
    // password-protected zip files (ZipCrypto and AES): reading, and creating AES-256 zips
    implementation(libs.zip4j)
    // RAR and RAR5 (read only, no decryption): libarchive with prebuilt native code, not for F-Droid
    "defaultImplementation"(libs.libarchive.android)
    implementation(libs.bouncycastle)
    // Telos PDF tools (adapted from PaperKnife+): PDF editing. Usages moved
    // here in stage 2 (services.files.pdf), so implementation().
    implementation(libs.pdfbox.android)
    implementation(libs.androidx.exifinterface)
    testImplementation(libs.bundles.tests)
    // Exercise actual JSON parsing in JVM unit tests (not Android's mockable stub).
    testImplementation("org.json:json:20261213")
}

// Bouncy Castle comes in with several versions (sshj, other libraries); the parts must match or the classes are duplicated.
// This block moved with the Files group from :app:ui; :app:ui keeps its own
// copy while pdfbox (jdk15to18 builds) still resolves through it.
configurations.all {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
    resolutionStrategy.eachDependency {
        if (requested.group == "org.bouncycastle") useVersion(libs.versions.bouncycastle.get())
    }
}

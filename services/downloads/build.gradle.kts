import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("telos.android.library")
    alias(libs.plugins.kotlin.plugin.serialization)
}

// The yt-dlp runtime (Python + yt-dlp + FFmpeg, youtubedl-android) adds roughly 80 MB per ABI to the APK, so it is
// optional: build with -Ptelos.media=true (or telos.media=true in gradle.properties) to include it.
val mediaRuntime = (findProperty("telos.media") as String?)?.toBoolean() == true

android {

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    namespace = "de.mm20.launcher2.downloads"

    sourceSets {
        getByName("main") {
            val dir = if (mediaRuntime) "src/mediaOn/java" else "src/mediaOff/java"
            java.directories.add(dir)
            kotlin.directories.add(dir)
        }
    }
}

dependencies {
    implementation(libs.bundles.kotlin)
    implementation(libs.androidx.core)
    implementation(libs.koin.android)
    implementation(libs.androidx.work)
    implementation(libs.okhttp)
    // The torrent engine runs in the one shared libtorrent session (TorrentSession in :services:comms)
    implementation(libs.libtorrent4j)
    implementation(project(":services:comms"))
    // WireGuard proxies of Telos Network for torrents (TorrentProxyGate)
    implementation(project(":services:network"))

    if (mediaRuntime) {
        implementation(libs.youtubedl.library)
        implementation(libs.youtubedl.ffmpeg)
    }

    implementation(project(":core:base"))
    implementation(project(":core:i18n"))

    testImplementation(libs.bundles.tests)
}

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        maven("https://raw.githubusercontent.com/guardianproject/gpmaven/master") {
            content { includeGroup("info.guardianproject") }
        }
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.TeamNewPipe")
                includeGroup("cz.adaptech.tesseract4android")
                includeGroup("com.github.UnifiedPush")
                includeGroup("com.github.davotoula")
                includeGroup("com.github.lincollincol")
                includeGroup("com.github.rikkahub.jlatexmath-android")
            }
        }
        google()
        mavenCentral()
    }
}

// Dependabot maps plugin-classpath transitives to this file. Pin CVE-patched
// versions here. jackson-annotations uses the matching two-component version.
val telosPluginCvePins = listOf(
    // GHSA-r937-wjx7-w2jp: AGP 9.5.3 transitively requests Kotlin 2.2.10.
    "org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21",
    "com.google.guava:guava:33.8.0-jre",
    "org.jsoup:jsoup:1.24.1",
    "org.freemarker:freemarker:2.3.35",
    "org.bouncycastle:bcprov-jdk18on:1.87",
    "org.bouncycastle:bcpkix-jdk18on:1.87",
    "org.bouncycastle:bcutil-jdk18on:1.87",
    "org.jdom:jdom2:2.0.6.1",
    "org.apache.httpcomponents:httpclient:4.5.14",
    "org.bitbucket.b_c:jose4j:0.9.7",
    "org.apache.commons:commons-lang3:3.22.0",
    "io.opentelemetry:opentelemetry-api:1.69.1",
    "io.opentelemetry:opentelemetry-context:1.69.1",
    "com.fasterxml.jackson.core:jackson-core:2.23.1",
    "com.fasterxml.jackson.core:jackson-databind:2.23.1",
    "com.fasterxml.jackson.core:jackson-annotations:2.23",
    "com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.23.1",
    "com.squareup.wire:wire-runtime:7.2.2",
    "com.squareup.wire:wire-runtime-jvm:7.2.2",
)

val telosPluginCvePinByModule = telosPluginCvePins.associate { coord ->
    val parts = coord.split(":")
    (parts[0] to parts[1]) to parts[2]
}

gradle.beforeProject {
    buildscript.configurations.configureEach {
        resolutionStrategy {
            force(*telosPluginCvePins.toTypedArray())
            eachDependency {
                if (requested.group == "org.bouncycastle") {
                    useVersion("1.87")
                    return@eachDependency
                }
                telosPluginCvePinByModule[requested.group to requested.name]?.let { useVersion(it) }
            }
        }
    }
}

include(":app:app")
include(":app:ui")
include(":feature:ui-common")
include(":feature:calculator")
include(":feature:notes")
include(":feature:weather")
include(":feature:camera")
include(":feature:fit")
include(":feature:files")
include(":feature:sync")
include(":feature:keyboard")
include(":feature:downloads")
include(":feature:store")
include(":feature:network")
include(":feature:desktopmode")
include(":feature:system")
include(":feature:games")
include(":feature:media-akou")
include(":feature:media-music")
include(":feature:media-photos")
include(":feature:media-trim")
include(":feature:media-tv")
include(":feature:media-youtube")
include(":feature:media-docs")
include(":feature:media-hub")
include(":feature:media-video")
include(":feature:comms")
include(":feature:appearance")
include(":feature:applock")
include(":feature:locale")
include(":feature:integrations")
include(":baselineprofile")

include(":core:base")
include(":core:crashreporter")
include(":core:compat")
include(":core:preferences")
include(":core:ktx")
include(":core:i18n")
include(":data:database")
include(":core:permissions")
include(":core:shared")

include(":data:appshortcuts")
include(":data:customattrs")
include(":data:applications")
include(":data:calendar")
include(":data:calculator")
include(":data:themes")
include(":data:contacts")
include(":data:currencies")
include(":data:files")
include(":data:unitconverter")
include(":data:websites")
include(":data:webappshortcuts")
include(":data:wikipedia")
include(":data:widgets")
include(":data:weather")
include(":data:notifications")
include(":data:search-actions")
include(":data:searchable")
include(":data:plugins")

include(":services:accounts")
include(":services:tags")
include(":services:search")
include(":services:badges")
include(":services:icons")
include(":services:backup")
include(":services:music")
include(":services:files")
include(":services:speech")
include(":services:camera")
include(":services:health")

include(":libs:material-color-utilities")
include(":libs:nextcloud")
include(":libs:owncloud")
include(":libs:webdav")
include(":libs:address-formatter")
include(":services:global-actions")
include(":services:widgets")
include(":services:favorites")

include(":plugins:sdk")
include(":data:locations")
include(":services:plugins")
include(":core:devicepose")
include(":core:profiles")
include(":data:i18n")
include(":services:feed")
include(":services:freeze")
include(":services:wallpapers")
include(":services:context-profiles")
include(":services:desktop-mode")
include(":services:applock")
include(":services:app-management")
include(":services:store")
include(":services:network")
include(":data:store")
include(":services:comms")
include(":data:comms")
include(":services:downloads")

include(":libs:appops-next")
include(":libs:shizuku-next")

include(":ui-kmp")

// JVM Linux desktop sources are removed. Android Dex/desktop-mode stays in :services:desktop-mode.
include(":services:keepasstl")
include(":libs:kotpass")

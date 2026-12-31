pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"

// Mirror the CVE pins from the root settings.gradle.kts: this included build
// resolves the convention plugins' AGP classpath on its own, so without the
// pins its transitive versions (guava, jdom2, httpclient, bouncycastle, ...)
// can fall below the minima enforced by
// tools/validation/security-dependencies.init.gradle in CI.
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
    configurations.configureEach {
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

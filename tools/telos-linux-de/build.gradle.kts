plugins {
    kotlin("jvm") version "2.1.0"
    kotlin("plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    application
}

group = "com.dimitris.telos"
version = (project.findProperty("telosVersion") as String?) ?: "1.0.0"

repositories {
    google()
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

private val lowRamJvmArgs = listOf(
    "-XX:+UseSerialGC",
    "-Xms32m",
    "-Xmx192m",
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=25",
    "-XX:+CompactStrings",
    "-XX:+TieredCompilation",
    "-XX:TieredStopAtLevel=1",
)

application {
    mainClass.set("com.dimitris.telos.desktop.MainKt")
    applicationDefaultJvmArgs = lowRamJvmArgs
}

compose.desktop {
    application {
        mainClass = "com.dimitris.telos.desktop.MainKt"
        jvmArgs.addAll(lowRamJvmArgs)
        nativeDistributions {
            packageName = "telos-desktop"
            packageVersion = version.toString().substringBefore("-").ifBlank { "1.0.0" }
            description = "Telos Native Linux Desktop Environment"
            vendor = "Telos Launcher"
        }
    }
}

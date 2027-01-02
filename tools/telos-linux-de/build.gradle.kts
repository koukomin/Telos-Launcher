plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    application
}

group = "com.dimitris.telos.desktop"
version = (project.findProperty("telosVersion") as String?) ?: "1.0.0"

repositories {
    google()
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
}

private val lowRamJvmArgs = listOf(
    "-Xms32m",
    "-Xmx256m",
    "-XX:+UseSerialGC",
    "-XX:MaxHeapFreeRatio=35",
    "-XX:MinHeapFreeRatio=15",
    "-XX:+UseStringDeduplication",
    "-XX:+ExitOnOutOfMemoryError",
)

application {
    mainClass.set("com.dimitris.telos.desktop.MainKt")
    applicationDefaultJvmArgs = lowRamJvmArgs
}

// The Gradle application plugin owns run/installDist. Declaring a second
// compose.desktop.application registers a conflicting run task. The Compose
// plugin remains enabled for its desktop dependencies and compiler integration.

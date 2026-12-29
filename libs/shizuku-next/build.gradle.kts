import java.nio.ByteBuffer
import java.security.MessageDigest
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.*
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.hidden.refine)
}

val telosNdkVersion = "27.0.12077973"

// Hash the inputs to the built-in server, without any launcher version or APK bytes.
@CacheableTask
abstract class ShizukuServerIdentity : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val sourceRoot: DirectoryProperty
    @get:Input abstract val buildInputs: ListProperty<String>
    @get:OutputDirectory abstract val assets: DirectoryProperty

    @TaskAction
    fun generate() {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(bytes: ByteArray) {
            digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        buildInputs.get().forEach { add(it.toByteArray(Charsets.UTF_8)) }
        val root = sourceRoot.get().asFile
        sources.files.map { it.relativeTo(root).invariantSeparatorsPath to it }
            .sortedBy { it.first }.forEach { (name, file) ->
                add(name.toByteArray(Charsets.UTF_8))
                add(file.readBytes())
            }
        val fingerprint = digest.digest().joinToString("") { "%02x".format(it) }
        assets.file("telos-shizuku-server.sha256").get().asFile.apply {
            parentFile.mkdirs()
            writeText(fingerprint, Charsets.US_ASCII)
        }
    }
}

val serverJavaSources = listOf(
    "src/main/java",
    "server/src/main/java",
    "starter/src/main/java",
    "common/src/main/java",
    "server-shared/src/main/java",
    "rish/src/main/java",
)

val shizukuServerIdentity = tasks.register<ShizukuServerIdentity>("generateShizukuServerIdentity") {
    sourceRoot.set(layout.projectDirectory)
    sources.from((serverJavaSources + listOf("jni")).map { fileTree(it) })
    sources.from("build.gradle.kts", "consumer-rules.pro", "src/main/AndroidManifest.xml")
    buildInputs.set(listOf(libs.versions.shizuku.get(), libs.versions.hidden.refine.get()))
    assets.set(layout.buildDirectory.dir("generated/shizuku-server-assets"))
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(shizukuServerIdentity, ShizukuServerIdentity::assets)
}

android {
    namespace = "rikka.shizuku.server"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            abiFilters += if (findProperty("telos.abi") == "x86_64") {
                listOf("x86_64")
            } else {
                listOf("arm64-v8a", "armeabi-v7a")
            }
        }
        externalNativeBuild {
            cmake {
                targets("libshizuku.so", "adb", "rish")
                // app_process must not resolve a different system C++ runtime.
                // JNI libraries exchange only Java values, never C++ objects.
                arguments("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }
    buildFeatures {
        prefab = true
        aidl = false
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlin {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    ndkVersion = telosNdkVersion
    externalNativeBuild {
        cmake { path = file("jni/CMakeLists.txt") }
    }
    sourceSets {
        getByName("main") {
            manifest.srcFile("src/main/AndroidManifest.xml")
            java.directories.clear()
            java.directories.addAll(serverJavaSources)
            kotlin.directories.clear()
            kotlin.directories.addAll(serverJavaSources)
        }
    }
}

dependencies {
    testImplementation(libs.junit)
    // Current Apache-2.0 BoringSSL; non-LTO archive works with the pinned NDK.
    implementation("io.github.vvb2060.ndk:boringssl:20251124")
    implementation(libs.kotlin.stdlib)
    implementation("androidx.annotation:annotation:1.11.0")
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("dev.rikka.rikkax.parcelablelist:parcelablelist:2.0.1")
    implementation("dev.rikka.hidden:compat:4.4.0")
    compileOnly("dev.rikka.hidden:stub:4.4.0")
    compileOnly("dev.rikka.tools.refine:annotation:${libs.versions.hidden.refine.get()}")
    annotationProcessor("dev.rikka.tools.refine:annotation-processor:${libs.versions.hidden.refine.get()}")
    compileOnly(libs.androidx.core)
    // Client types (BinderContainer, ShizukuApiConstants) come from Maven api/provider.
    compileOnly(libs.shizuku.api)
    compileOnly(libs.shizuku.provider)
    compileOnly(libs.shizuku.aidl)
}

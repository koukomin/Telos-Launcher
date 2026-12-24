package de.mm20.launcher2.ui.sync

import android.content.Context
import android.os.Build
import de.mm20.launcher2.ktx.ShizukuProcesses
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

internal class AndroidCli(private val context: Context) : Cli {
    private val bundled = File(context.applicationInfo.nativeLibraryDir, "librclone.so").path
    private val prefs = context.getSharedPreferences("telos-sync-runtime", Context.MODE_PRIVATE)
    private val tmp = "/data/local/tmp/telos_sync"
    // Never execute a shell-writable binary as root.
    private val rootDir = "/data/adb/telos_sync"
    private val dir get() = if (tier == Tier.ROOT) rootDir else tmp
    private var binary = bundled
    private var tier = Tier.STANDARD
    private var version = "—"
    @Volatile private var process: Process? = null
    @Volatile private var cancelled = false
    val work get() = requireNotNull(context.getExternalFilesDir("sync-work")).path
    fun cancel() {
        cancelled = true
        runCatching { process?.destroy() }
    }

    private fun spawn(args: List<String>, env: Map<String, String> = emptyMap()): Process = when (tier) {
        Tier.STANDARD -> ProcessBuilder(args).apply { environment().putAll(env) }.start()
        Tier.ROOT -> ProcessBuilder("su", "-p", "-c", "exec " + args.joinToString(" ", transform = ::shellArg))
            .apply { environment().putAll(env) }.start()
        Tier.SHIZUKU -> ShizukuProcesses.start(args.toTypedArray(),
            (env + ("PATH" to "/system/bin")).map { "${it.key}=${it.value}" }.toTypedArray(), retryOnSpawnFailure = false)
    }

    private fun execute(args: List<String>, env: Map<String, String> = emptyMap(), input: File? = null,
                        log: (String) -> Unit = {}, outputLimit: Int? = null): Output {
        check(!cancelled)
        val child = spawn(args, env)
        process = child
        try {
            check(!cancelled)
            val errors = thread(isDaemon = true) {
                runCatching { child.errorStream.bufferedReader().useLines { it.forEach(log) } }
            }
            child.outputStream.use { out -> input?.inputStream()?.use { it.copyTo(out) } }
            val text = child.inputStream.use { stream ->
                if (outputLimit == null) stream.bufferedReader().readText() else readBoundedUtf8(stream, outputLimit)
            }
            val code = child.waitFor()
            errors.join()
            check(!cancelled)
            return Output(code, text)
        } finally {
            process = null
            runCatching { child.destroy() }
        }
    }

    fun detect() {
        ShizukuProcesses.init(context)
        tier = selectTier({
            val p = ProcessBuilder("su", "-c", "id -u").start()
            try { p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0 && p.inputStream.bufferedReader().readLine() == "0" }
            finally { p.destroy() }
        }, ShizukuProcesses::available)
        while (true) {
            binary = bundled
            val ok = runCatching {
                if (tier != Tier.STANDARD) {
                    val expected = prefs.getString("$tier.digest", null)
                    if (expected != null && execute(listOf("/system/bin/sha256sum", "$dir/rclone")).text.substringBefore(' ') == expected) binary = "$dir/rclone"
                }
                version = execute(listOf(binary, "version")).checked().lineSequence().first().removePrefix("rclone ")
            }.isSuccess
            if (ok || tier == Tier.STANDARD) {
                if (!ok) version = "—"
                SyncStore.mode.value = "$tier · rclone $version"
                return
            }
            tier = if (tier == Tier.ROOT && ShizukuProcesses.available()) Tier.SHIZUKU else Tier.STANDARD
        }
    }

    private fun useStandard() {
        tier = Tier.STANDARD
        binary = bundled
        version = runCatching { execute(listOf(binary, "version")).checked().lineSequence().first().removePrefix("rclone ") }.getOrDefault("—")
        SyncStore.mode.value = "$tier · rclone $version"
    }

    fun update() {
        detect()
        if (tier == Tier.STANDARD) {
            SyncStore.mode.value += " · APK"
            return
        }
        SyncStore.mode.value += " · …"
        try {
            installLatest()
            detect()
            SyncStore.mode.value += " ✓"
        } catch (e: Exception) {
            SyncStore.mode.value = "$tier · rclone $version · ⚠"
            throw e
        }
    }

    private fun installLatest() {
        val arch = when (Build.SUPPORTED_ABIS.first()) {
            "arm64-v8a" -> "arm64"
            "x86_64" -> "amd64"
            else -> return
        }
        val release = Release(context.cacheDir) { path ->
            URL("https://downloads.rclone.org/$path").openConnection().apply {
                connectTimeout = 15000
                readTimeout = 60000
            }.getInputStream()
        }
        release.update(if (version == "—") "" else version, arch) { file, tag ->
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { java.security.DigestInputStream(it, digest).copyTo(Discard) }
            val hash = digest.digest().hex()
            val part = "$dir/.${UUID.randomUUID()}"
            val script = "set -eu; umask 077; mkdir -p $dir; trap 'rm -f $part' EXIT; cat >$part; " +
                "echo '$hash  $part' | sha256sum -c -; chmod 755 $part; mv -f $part $dir/rclone"
            execute(listOf("/system/bin/sh", "-c", script), input = file).checked()
            check(prefs.edit().putString("$tier.digest", hash).putString("$tier.version", tag).commit())
        }
    }

    override fun run(args: List<String>, log: (String) -> Unit): Output = runInternal(args, log, null)

    fun runBounded(args: List<String>, limit: Int): Output {
        require(limit in 1..65536)
        return runInternal(args, {}, limit)
    }

    private fun runInternal(args: List<String>, log: (String) -> Unit, outputLimit: Int?): Output {
        // Recheck at dispatch, since binder availability may change after the version probe.
        if (tier.beforeDispatch(ShizukuProcesses::available) != tier) useStandard()
        val setup = SyncStore.load(context)
        val folder = if (tier == Tier.SHIZUKU) File(work) else context.noBackupFilesDir
        val file = File.createTempFile("sync", ".conf", folder)
        try {
            val config = setup.config.ifEmpty { NativeConfig.encrypt("", setup.password) }
            file.writeText(config)
            val result = execute(listOf(binary, "--config=${file.path}", "--ask-password=false", "--cache-dir=$work") + args,
                configEnv(setup.password) + ("SSL_CERT_DIR" to "/system/etc/security/cacerts"), log = log, outputLimit = outputLimit)
            val refreshed = file.readText()
            if (refreshed != config) {
                NativeConfig.decrypt(refreshed, setup.password)
                SyncStore.save(context, SyncStore.load(context).copy(config = refreshed))
            }
            return result
        } catch (e: Exception) {
            if (tier.beforeDispatch(ShizukuProcesses::available) != tier) {
                useStandard()
            }
            throw e
        } finally {
            file.delete()
            File(file.path + ".old").delete()
        }
    }

    private object Discard : java.io.OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    companion object {
        fun resolveBinaryPath(context: Context): String {
            val prefs = context.getSharedPreferences("telos-sync-runtime", Context.MODE_PRIVATE)
            for ((tier, path) in listOf(
                Tier.ROOT to "/data/adb/telos_sync/rclone",
                Tier.SHIZUKU to "/data/local/tmp/telos_sync/rclone",
            )) {
                if (prefs.getString("$tier.digest", null) != null && File(path).exists()) {
                    return path
                }
            }
            return File(context.applicationInfo.nativeLibraryDir, "librclone.so").path
        }
    }
}

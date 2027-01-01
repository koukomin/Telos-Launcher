package de.mm20.launcher2.ui.sync

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

enum class Tier { ROOT, SHIZUKU, STANDARD }
fun selectTier(root: () -> Boolean, shizuku: () -> Boolean) = when {
    runCatching(root).getOrDefault(false) -> Tier.ROOT
    runCatching(shizuku).getOrDefault(false) -> Tier.SHIZUKU
    else -> Tier.STANDARD
}

fun Tier.beforeDispatch(connected: () -> Boolean): Tier =
    if (this == Tier.SHIZUKU && !runCatching(connected).getOrDefault(false)) Tier.STANDARD else this

class Release(private val cache: File, private val get: (String) -> InputStream) {
    // Bounded before the checksum: a broken/hostile server must not fill the
    // cache (or memory) first and be rejected only afterwards.
    private fun text(path: String) =
        get(path).use { readBoundedText(it, MAX_TEXT_BYTES).trim() }
    fun update(current: String, arch: String, install: (File, String) -> Unit): String {
        val version = text("version.txt").removePrefix("rclone ")
        require(version.matches(Regex("v[0-9]+\\.[0-9]+\\.[0-9]+")))
        if (current.isNotEmpty()) {
            val old = current.drop(1).split('.').map(String::toInt)
            val new = version.drop(1).split('.').map(String::toInt)
            if (new.zip(old).firstOrNull { it.first != it.second }?.let { it.first > it.second } != true) return current
        }
        require(arch == "arm64" || arch == "amd64")
        val base = "rclone-$version-linux-$arch"
        val expected = text("$version/SHA256SUMS").lineSequence().map { it.trim().split(Regex("\\s+")) }
            .singleOrNull { it.size == 2 && it.last() == "$base.zip" }?.first() ?: throw SecurityException()
        val zip = File.createTempFile("rclone", ".zip", cache)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            get("$version/$base.zip").use { input ->
                java.security.DigestInputStream(input, digest).use { source ->
                    zip.outputStream().use { copyBounded(source, it, MAX_ZIP_BYTES) }
                }
            }
            if (digest.digest().hex() != expected) throw SecurityException("Invalid rclone checksum")
            ZipFile(zip).use { archive ->
                val entry = requireNotNull(archive.getEntry("$base/rclone"))
                require(entry.size in 1..200_000_000)
                val binary = File.createTempFile("rclone", ".bin", cache)
                try {
                    archive.getInputStream(entry).use { source ->
                        binary.outputStream().use { copyBounded(source, it, MAX_BINARY_BYTES) }
                    }
                    install(binary, version)
                } finally { binary.delete() }
            }
        } finally { zip.delete() }
        return version
    }
}

fun shellArg(value: String) = "'" + value.replace("'", "'\\''") + "'"
fun configEnv(password: String) = mapOf("RCLONE_CONFIG_PASS" to password)


// Each acquired resource is released even if acquiring the second lock or notifying fails.
internal inline fun <T> withTransferLocks(acquireWake: () -> Unit, releaseWake: () -> Unit,
                                         acquireWifi: () -> Unit, releaseWifi: () -> Unit, block: () -> T): T {
    acquireWake()
    try {
        acquireWifi()
        try { return block() } finally { releaseWifi() }
    } finally { releaseWake() }
}

private const val MAX_TEXT_BYTES = 1024 * 1024
private const val MAX_ZIP_BYTES = 250L * 1024 * 1024
private const val MAX_BINARY_BYTES = 200L * 1024 * 1024

/** Copies at most [maxBytes]; throws (caller deletes the temp file) instead of filling the disk. */
internal fun copyBounded(input: InputStream, output: java.io.OutputStream, maxBytes: Long): Long {
    val buf = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        total += n
        if (total > maxBytes) throw SecurityException("download exceeds size limit")
        output.write(buf, 0, n)
    }
    return total
}

package de.mm20.launcher2.data.store.fetcher

import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Date
import java.util.Locale
import java.util.jar.JarFile
import java.util.zip.ZipFile
import org.json.JSONObject

/** A repository is a specific HTTPS origin/path and an independently trusted certificate pin. */
internal data class FDroidRepository(val baseUrl: String, val certificateSha256: String) {
    fun fileUrl(name: String): String {
        val basename = name.removePrefix("/")
        require(basename.length in 1..255 && FILE_NAME.matches(basename) &&
            basename != "." && basename != "..") { "Unsafe F-Droid repository filename" }
        return "$baseUrl/$basename"
    }

    companion object {
        // Public repository signer pins published independently of the downloaded JAR:
        // https://f-droid.org/en/docs/Release_Channels_and_Signing_Keys/
        // https://apt.izzysoft.de/fdroid/index/info
        const val FDROID_PIN = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"
        const val IZZY_PIN = "3bf0d6abfeae2f401707b6d966be743bf0eee49c2561b9ba39073711f628937a"
        private val PART = Regex("[A-Za-z0-9._~-]+")
        private val FILE_NAME = Regex("[A-Za-z0-9._+~-]+")
        private val HASH = Regex("[a-fA-F0-9]{64}")

        fun sha256(value: String?): String? =
            value?.takeIf(HASH::matches)?.lowercase(Locale.ROOT)

        fun parse(raw: String): FDroidRepository {
            require(raw.length <= 2048) { "F-Droid repository URL exceeds its size limit" }
            val uri = URI(raw.trim())
            val host = uri.host?.lowercase(Locale.ROOT)
            require(uri.scheme.equals("https", ignoreCase = true) && host != null &&
                uri.rawUserInfo == null && uri.rawFragment == null &&
                (uri.port == -1 || uri.port in 1..65535)) { "F-Droid requires a valid HTTPS repository URL" }
            val path = uri.rawPath.orEmpty().trimEnd('/')
            require(path.isEmpty() || (path.startsWith('/') && path.drop(1).split('/').all {
                it.length <= 255 && PART.matches(it) && it != "." && it != ".."
            })) { "Unsafe F-Droid repository path" }
            val known = if (uri.port == -1 || uri.port == 443) when {
                host == "f-droid.org" && path in setOf("/repo", "/archive") -> FDROID_PIN
                host == "apt.izzysoft.de" && path == "/fdroid/repo" -> IZZY_PIN
                else -> null
            } else null
            val explicit = uri.query?.let { query ->
                require(query.startsWith("fingerprint=") && !query.contains('&')) {
                    "F-Droid repository query must specify only its certificate fingerprint"
                }
                sha256(query.removePrefix("fingerprint=").replace(":", ""))
                    ?: throw IllegalArgumentException("Invalid F-Droid certificate fingerprint")
            }
            require(known == null || explicit == null || known == explicit) {
                "F-Droid fingerprint disagrees with the trusted repository pin"
            }
            val pin = known ?: explicit ?: throw IllegalArgumentException(
                "Unverified F-Droid repository: configure its independently obtained SHA-256 certificate fingerprint",
            )
            val port = if (uri.port == 443) -1 else uri.port
            val base = URI("https", null, host, port, path, null, null).toASCIIString()
            return FDroidRepository(base, pin)
        }
    }
}

internal data class FDroidEntry(val indexSha256: String, val size: Long, val timestamp: Long)

/**
 * F-Droid v2 signs entry.json inside entry.jar, which authenticates the exact
 * byte length and SHA-256 of index-v2.json. The latter authenticates each APK
 * hash. A digest from an unsigned web API is not a trusted signature.
 */
internal object FDroidIndexSecurity {
    const val MAX_ENTRY_JAR_BYTES = 256L * 1024
    const val MAX_INDEX_BYTES = 192L * 1024 * 1024
    private const val MAX_EXPANDED_ENTRY_BYTES = 2L * 1024 * 1024
    private const val MAX_ENTRY_AGE_MILLIS = 45L * 24 * 60 * 60 * 1000
    private const val MAX_CLOCK_SKEW_MILLIS = 24L * 60 * 60 * 1000
    private val META = Regex("META-INF/(?:MANIFEST\\.MF|[A-Za-z0-9_-]+\\.(?:SF|RSA|DSA|EC))", RegexOption.IGNORE_CASE)

    fun digest(bytes: ByteArray): String = bytes.joinToString("") {
        "%02x".format(Locale.ROOT, it.toInt() and 0xff)
    }

    fun verifyEntry(file: File, pin: String, nowMillis: Long): FDroidEntry {
        require(FDroidRepository.sha256(pin) == pin && file.length() in 1..MAX_ENTRY_JAR_BYTES) {
            "Invalid F-Droid entry archive or certificate pin"
        }
        // Check the small archive before JarFile loads signature/manifest entries.
        // No entry is extracted to a filesystem path; bound actual decompressed bytes.
        ZipFile(file).use { zip ->
            val names = mutableSetOf<String>()
            var expanded = 0L
            val entries = zip.entries()
            val buffer = ByteArray(8192)
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                require(names.size < 32 && names.add(name.uppercase(Locale.ROOT))) { "Duplicate F-Droid JAR entry" }
                require(name == "entry.json" || name == "META-INF/" && entry.isDirectory || META.matches(name)) {
                    "Unexpected F-Droid JAR entry"
                }
                require(entry.size in 0..MAX_EXPANDED_ENTRY_BYTES) { "Invalid F-Droid JAR entry size" }
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        expanded += count
                        require(expanded <= MAX_EXPANDED_ENTRY_BYTES) { "Expanded F-Droid entry is too large" }
                    }
                }
            }
        }

        return JarFile(file, true).use { jar ->
            val entry = jar.getJarEntry("entry.json") ?: error("No F-Droid entry.json")
            // Verification is triggered by reading all of the signed payload.
            // JarFile (not JarInputStream) handles real repositories' signature entries
            // appearing after the JSON payload in the ZIP.
            val payload = jar.getInputStream(entry).use { it.readBytes() }
            require(payload.size <= MAX_EXPANDED_ENTRY_BYTES) { "F-Droid entry is too large" }
            val signer = entry.codeSigners?.singleOrNull()
                ?.signerCertPath?.certificates?.firstOrNull() as? X509Certificate
                ?: error("Missing or ambiguous F-Droid entry signature")
            val fingerprint = digest(MessageDigest.getInstance("SHA-256").digest(signer.encoded))
            require(fingerprint == pin) { "F-Droid repository signing certificate does not match" }
            signer.checkValidity(Date(nowMillis))
            descriptor(JSONObject(payload.toString(Charsets.UTF_8)), nowMillis)
        }
    }

    fun descriptor(json: JSONObject, nowMillis: Long): FDroidEntry {
        val index = json.getJSONObject("index")
        require(index.getString("name") == "/index-v2.json") { "Unexpected F-Droid index filename" }
        val sha = FDroidRepository.sha256(index.optString("sha256"))
            ?: error("Missing F-Droid index SHA-256")
        val size = index.getLong("size")
        require(size in 1..MAX_INDEX_BYTES) { "F-Droid index size exceeds the limit" }
        val time = json.getLong("timestamp")
        require(time > 0 && time <= nowMillis + MAX_CLOCK_SKEW_MILLIS &&
            time >= nowMillis - MAX_ENTRY_AGE_MILLIS) { "F-Droid signed entry is expired or has an invalid timestamp" }
        return FDroidEntry(sha, size, time)
    }

    fun verifyIndex(file: File, entry: FDroidEntry) {
        require(file.length() == entry.size && entry.size in 1..MAX_INDEX_BYTES) { "F-Droid index size mismatch" }
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                md.update(buffer, 0, count)
            }
        }
        require(digest(md.digest()) == entry.indexSha256) { "F-Droid index SHA-256 mismatch" }
    }
}

internal data class FDroidApk(
    val key: String, val name: String, val sha256: String, val size: Long,
    val versionCode: Long, val versionName: String, val added: Long?,
    val abis: List<String>, val minSdk: Int?, val maxSdk: Int?, val signers: List<String>,
    val releaseChannels: List<String>,
)

internal object FDroidApkSelection {
    fun choose(
        candidates: List<FDroidApk>, repo: FDroidRepository, preferredSigner: String?,
        suggestedVersion: Long?, deviceAbis: List<String>, sdk: Int,
    ): FDroidApk? {
        val signer = preferredSigner?.let { FDroidRepository.sha256(it) ?: return null }
        val compatible = candidates.filter { apk ->
            val digest = FDroidRepository.sha256(apk.sha256)
            digest != null && digest == FDroidRepository.sha256(apk.key) &&
                apk.versionCode > 0 && apk.size > 0 &&
                apk.name.endsWith(".apk", ignoreCase = true) &&
                runCatching { repo.fileUrl(apk.name) }.isSuccess &&
                apk.releaseChannels.isEmpty() &&
                (apk.abis.isEmpty() || apk.abis.any { it in deviceAbis }) &&
                (apk.minSdk == null || apk.minSdk <= sdk) &&
                (apk.maxSdk == null || apk.maxSdk >= sdk) &&
                (signer == null || apk.signers.any { FDroidRepository.sha256(it) == signer })
        }
        val recommended = compatible.filter { it.versionCode == suggestedVersion }.ifEmpty { compatible }
        return recommended.sortedWith(
            compareByDescending<FDroidApk> { it.versionCode }
                .thenBy { apk -> apk.abis.mapNotNull { abi -> deviceAbis.indexOf(abi).takeIf { it >= 0 } }.minOrNull() ?: deviceAbis.size }
                .thenBy { it.sha256 },
        ).firstOrNull()
    }
}

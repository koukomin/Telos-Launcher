package de.mm20.launcher2.store.model

import android.os.Build
import java.net.URI
import java.util.Locale

/** One downloadable file of a release. */
data class ReleaseAsset(val name: String, val url: String, val size: Long? = null)

/**
 * Chooses the APK to install from the files of a release: only .apk files, only those matching the
 * user's filter, and when a release has one APK per CPU type the one that fits this phone.
 */
object ApkPicker {
    // Match complete filename tokens only, longest alternatives first. In particular,
    // x86_64 is never simultaneously interpreted as x86, nor is "farm" as arm.
    private val abiPattern = Regex(
        """(?<![\p{L}\p{N}])(?:arm64-v8a|aarch64|arm64|armeabi-v7a|armv7a|armv7|armeabi|arm|x86_64|x86-64|x64|x86|i386)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE,
    )

    fun pick(assets: List<ReleaseAsset>, nameRegex: String?): ReleaseAsset? =
        pick(assets, nameRegex, Build.SUPPORTED_ABIS?.toList().orEmpty())

    /** Explicit ABI list keeps compatibility ranking deterministic in JVM tests. */
    internal fun pick(
        assets: List<ReleaseAsset>,
        nameRegex: String?,
        supportedAbis: List<String>,
    ): ReleaseAsset? {
        var candidates = assets.filter { it.name.substringBefore('?').endsWith(".apk", ignoreCase = true) }
        if (!nameRegex.isNullOrBlank()) {
            val regex = runCatching { Regex(nameRegex) }.getOrNull()
            if (regex != null) candidates = candidates.filter { regex.containsMatchIn(it.name) }
        }
        val preferred = supportedAbis.map(::canonicalAbi)
        return candidates.mapNotNull { asset ->
            val rank = rank(asset, preferred) ?: return@mapNotNull null
            asset to rank
        }.minByOrNull { it.second }?.first
    }

    private fun rank(asset: ReleaseAsset, preferred: List<String>): Int? {
        val name = asset.name.substringBefore('?').substringAfterLast('/')
        val named = mentionedAbis(name)
        // GitLab's link label can be generic even when its actual APK path names
        // an ABI. Never infer architecture from a host, parent folder or query.
        val urlName = runCatching { URI(asset.url).path?.substringAfterLast('/') }.getOrNull()
        val fromUrl = urlName?.takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?.let(::mentionedAbis).orEmpty()
        val mentioned = when {
            named.isEmpty() -> fromUrl
            fromUrl.isEmpty() -> named
            else -> named.intersect(fromUrl).takeIf { it.isNotEmpty() } ?: return null
        }
        if (mentioned.isEmpty()) return 1 // universal/unknown: let Android inspect the downloaded APK
        val index = preferred.indexOfFirst { it in mentioned }
        // The preferred CPU first, then generic/universal, then other supported
        // CPUs. Explicitly incompatible files are ineligible even if the only file.
        return when {
            index < 0 -> null
            index == 0 -> 0
            else -> index * 2 + 2
        }
    }

    private fun mentionedAbis(fileName: String): Set<String> =
        abiPattern.findAll(fileName).map { canonicalAbi(it.value) }.toSet()

    private fun canonicalAbi(abi: String): String = when (val lower = abi.lowercase(Locale.ROOT)) {
        "arm64-v8a", "arm64", "aarch64" -> "arm64-v8a"
        "armeabi-v7a", "armv7a", "armv7", "arm" -> "armeabi-v7a"
        "armeabi" -> "armeabi"
        "x86_64", "x86-64", "x64" -> "x86_64"
        "x86", "i386" -> "x86"
        else -> lower
    }
}

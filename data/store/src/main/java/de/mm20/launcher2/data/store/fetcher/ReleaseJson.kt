package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.model.ApkPicker
import de.mm20.launcher2.store.model.ReleaseArtifact
import de.mm20.launcher2.store.model.ReleaseAsset
import org.json.JSONArray
import java.time.Instant

internal fun selectReleaseArtifact(
    releases: JSONArray,
    includePrereleases: Boolean,
    assetNameRegex: String?,
): ReleaseArtifact? {
    for (i in 0 until releases.length()) {
        val release = releases.getJSONObject(i)
        if (release.optBoolean("draft")) continue
        if (release.optBoolean("prerelease") && !includePrereleases) continue
        val assets = release.optJSONArray("assets") ?: continue
        val list = (0 until assets.length()).map { assets.getJSONObject(it) }.map {
            ReleaseAsset(it.optString("name"), it.optString("browser_download_url"), it.optLong("size").takeIf { s -> s > 0 })
        }
        val asset = ApkPicker.pick(list, assetNameRegex) ?: continue
        val digest = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("browser_download_url") == asset.url }
            ?.optString("digest")?.removePrefix("sha256:")?.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
        return ReleaseArtifact(
            version = release.optString("tag_name").removePrefix("v"),
            versionCode = null,
            size = asset.size,
            downloadUrl = asset.url,
            changelog = release.optString("body").ifBlank { null },
            publishedAt = release.optString("published_at").takeIf { it.isNotBlank() }
                ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            sha256 = digest,
        )
    }
    return null
}

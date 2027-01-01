package de.mm20.launcher2.data.store.media

import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import java.io.InputStream
import de.mm20.launcher2.store.media.StoreFdroidMedia
import de.mm20.launcher2.store.model.AppSource
import java.net.URI
import java.util.Locale

internal const val MAX_SCREENSHOTS = 12

/** Restrict this optional display lookup to the explicitly configured HTTPS repository. */
internal class FDroidMediaScope private constructor(
    private val repo: URI,
    private val packageName: String,
) {
    val indexUrl: String get() = "$repo/index-v1.json"
    val official: Boolean get() = repo.toString() == "https://f-droid.org/repo"
    val cacheKey: String get() = "$repo/$packageName"

    fun officialPackagePage(languageTag: String): String {
        val language = languageTag.substringBefore('-').lowercase(Locale.ROOT)
            .takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "en"
        return "https://f-droid.org/$language/packages/$packageName/"
    }

    /** F-Droid documented layout: repo/package/locale/screenshot-directory/file. */
    fun screenshotUrl(value: String): String? {
        val candidate = safeAbsolute(value) ?: return null
        val path = candidate.path ?: return null
        val prefix = "${repo.path}/$packageName/"
        if (!sameOrigin(candidate) || !path.startsWith(prefix)) return null
        val parts = path.removePrefix(prefix).split('/')
        if (parts.size != 3 || !validLocale(parts[0]) || parts[1] !in SCREENSHOT_DIRS ||
            !validImageName(parts[2])) return null
        return candidate.toASCIIString()
    }

    fun screenshotFile(locale: String, directory: String, filename: String): String? {
        if (!validLocale(locale) || directory !in SCREENSHOT_DIRS || !validImageName(filename)) return null
        return screenshotUrl(URI("https", null, repo.host, repo.port,
            "${repo.path}/$packageName/$locale/$directory/$filename", null, null).toASCIIString())
    }

    /** Preview links are explicit published videos, never embedded or fetched automatically.
     * Only canonical YouTube video IDs and same-repository direct media are supported. */
    fun videoUrl(value: String): String? {
        if (value.length > 2048) return null
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return null
        if (!validHttps(uri) || uri.rawFragment != null) return null
        if (uri.host.lowercase(Locale.ROOT) in setOf("www.youtube.com", "youtube.com", "m.youtube.com") &&
            uri.port in listOf(-1, 443) && uri.path == "/watch") {
            val id = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter('=')
            if (id?.matches(Regex("[A-Za-z0-9_-]{11}")) == true)
                return "https://www.youtube.com/watch?v=$id"
        }
        if (uri.host.equals("youtu.be", ignoreCase = true) && uri.port in listOf(-1, 443)) {
            val id = uri.path.removePrefix("/")
            if (id.matches(Regex("[A-Za-z0-9_-]{11}")))
                return "https://www.youtube.com/watch?v=$id"
        }
        val safe = safeAbsolute(value) ?: return null
        val prefix = "${repo.path}/$packageName/"
        if (!sameOrigin(safe) || !safe.path.startsWith(prefix)) return null
        val parts = safe.path.removePrefix(prefix).split('/')
        if (parts.size != 2 || !validLocale(parts[0]) ||
            !validFilename(parts[1]) || parts[1].substringAfterLast('.').lowercase(Locale.ROOT) !in setOf("mp4", "webm")) return null
        return safe.toASCIIString()
    }

    private fun sameOrigin(uri: URI): Boolean = uri.host.equals(repo.host, ignoreCase = true) &&
        (uri.port.takeIf { it != -1 } ?: 443) == (repo.port.takeIf { it != -1 } ?: 443)

    private fun safeAbsolute(value: String): URI? {
        if (value.length > 2048) return null
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return null
        if (!validHttps(uri) || uri.rawQuery != null || uri.rawFragment != null) return null
        val path = uri.path ?: return null
        if (uri.rawPath.contains(Regex("%(?:2[eEfF]|5[cC]|25)", RegexOption.IGNORE_CASE)) ||
            path.contains('\\') || path.split('/').any { it == "." || it == ".." || it.any(Char::isISOControl) }) return null
        return uri
    }

    companion object {
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+")
        private val SEGMENT = Regex("[A-Za-z0-9_~.-]+")
        private val HOST = Regex("(?i)[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+")
        private val NON_PUBLIC_SUFFIX = setOf("local", "localhost", "internal", "lan", "home", "onion", "test", "invalid")
        private val SCREENSHOT_DIRS = setOf("phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots", "tvScreenshots", "wearScreenshots")

        fun from(source: AppSource.FDroid): FDroidMediaScope? {
            if (source.packageName.length > 255 || !source.packageName.matches(PACKAGE_NAME)) return null
            val uri = runCatching { URI(source.repoUrl.trimEnd('/')) }.getOrNull() ?: return null
            if (!validHttps(uri) || uri.rawQuery != null || uri.rawFragment != null) return null
            val path = uri.rawPath.orEmpty()
            if (!path.startsWith('/') || path.removePrefix("/").split('/').any { !it.matches(SEGMENT) || it in setOf(".", "..") }) return null
            val normal = URI("https", null, uri.host.lowercase(Locale.ROOT), uri.port.takeIf { it != 443 } ?: -1, path, null, null)
            return FDroidMediaScope(normal, source.packageName)
        }

        private fun validHttps(uri: URI): Boolean {
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            return uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null &&
                host.length <= 253 && host.matches(HOST) && host.substringAfterLast('.').matches(Regex("[a-z][a-z0-9-]+")) &&
                host.substringAfterLast('.') !in NON_PUBLIC_SUFFIX && (uri.port == -1 || uri.port in 1..65535)
        }

        private fun validLocale(value: String) = value.length <= 35 &&
            value.matches(Regex("[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*"))

        private fun validFilename(value: String) = value.length in 1..200 &&
            value !in setOf(".", "..") && value.all { it.isLetterOrDigit() || it in " ._~+-" } &&
            value.trim() == value

        private fun validImageName(value: String) = validFilename(value) &&
            value.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("png", "jpg", "jpeg")
    }
}

private val ATTR = Regex("""([A-Za-z_:][-\w:.]*)\s*=\s*(["'])(.*?)\2""")
private val LIST_ITEM = Regex("""<li\b([^>]{0,1024})>(.{0,4096}?)</li\s*>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val IMAGE = Regex("""<img\b([^>]{0,2048})>""", RegexOption.IGNORE_CASE)
private val LINK = Regex("""<a\b([^>]{0,2048})>""", RegexOption.IGNORE_CASE)

private fun attributes(source: String): Map<String, String> = ATTR.findAll(source)
    .associate { it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[3].replace("&amp;", "&") }

/** The F-Droid package site renders repository index screenshots as li.js_slide.screenshot
 * containing an img src, and the optional published video as li#video containing a link.
 * No general HTML images, OpenGraph, README text, or embedded players are considered. */
internal fun parseOfficialFdroidMedia(html: String, scope: FDroidMediaScope): StoreFdroidMedia {
    if (!scope.official || html.length > 512 * 1024) return StoreFdroidMedia()
    val clean = html.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""<(script|style)\b[^>]*>.*?</\1\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
    val screenshots = linkedSetOf<String>()
    var video: String? = null
    for (li in LIST_ITEM.findAll(clean)) {
        val attrs = attributes(li.groupValues[1])
        val classes = attrs["class"].orEmpty().split(Regex("\\s+")).toSet()
        if ("js_slide" in classes && "screenshot" in classes && screenshots.size < MAX_SCREENSHOTS) {
            val src = IMAGE.find(li.groupValues[2])?.let { attributes(it.groupValues[1])["src"] }
            src?.let(scope::screenshotUrl)?.let(screenshots::add)
        } else if (attrs["id"] == "video" && video == null) {
            video = LINK.find(li.groupValues[2])?.let { attributes(it.groupValues[1])["href"] }?.let(scope::videoUrl)
        }
    }
    return StoreFdroidMedia(screenshots.toList(), video)
}

private data class LocalizedMedia(val screenshots: List<String>, val video: String?)

/** The documented index-v1 structure is apps[].localized[locale].phoneScreenshots = filenames.
 * Stream one app at a time (the caller bounds the entire input stream). Only the exact package
 * may contribute media, regardless of field order. Prefer device locale then F-Droid's en-US
 * default, without inventing image names. */
internal fun parseFdroidIndexMedia(
    input: InputStream,
    scope: FDroidMediaScope,
    packageName: String,
    languageTag: String,
): StoreFdroidMedia = JsonFactory().createParser(input).use { parser ->
    if (parser.nextToken() != JsonToken.START_OBJECT) return@use StoreFdroidMedia()
    while (parser.nextToken() == JsonToken.FIELD_NAME) {
        val rootField = parser.currentName
        parser.nextToken()
        if (rootField != "apps" || parser.currentToken != JsonToken.START_ARRAY) {
            parser.skipChildren()
            continue
        }
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken == null) break
            if (parser.currentToken != JsonToken.START_OBJECT) {
                parser.skipChildren()
                continue
            }
            var pkg: String? = null
            var localized = emptyMap<String, LocalizedMedia>()
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                val field = parser.currentName ?: ""
                parser.nextToken()
                when (field) {
                    "packageName" -> pkg = readString(parser)
                    "localized" -> if (pkg == null || pkg == packageName) localized = readLocalized(parser, scope) else parser.skipChildren()
                    else -> parser.skipChildren()
                }
            }
            if (parser.currentToken != JsonToken.END_OBJECT) break
            if (pkg == packageName) {
                val language = languageTag.substringBefore('-')
                val candidates = localized.entries.sortedWith(compareBy<Map.Entry<String, LocalizedMedia>> {
                    when {
                        it.key.equals(languageTag, ignoreCase = true) -> 0
                        it.key.substringBefore('-').equals(language, ignoreCase = true) -> 1
                        it.key.equals("en-US", ignoreCase = true) -> 2
                        it.key.substringBefore('-').equals("en", ignoreCase = true) -> 3
                        else -> 4
                    }
                }.thenBy { it.key })
                val shots = candidates.firstOrNull { it.value.screenshots.isNotEmpty() }?.value?.screenshots.orEmpty()
                val video = candidates.firstNotNullOfOrNull { it.value.video }
                return@use StoreFdroidMedia(shots, video)
            }
        }
    }
    StoreFdroidMedia()
}

private fun readString(parser: JsonParser): String? =
    if (parser.currentToken == JsonToken.VALUE_STRING) parser.text.takeIf { it.length <= 2048 }
    else { parser.skipChildren(); null }

private fun readLocalized(parser: JsonParser, scope: FDroidMediaScope): Map<String, LocalizedMedia> {
    if (parser.currentToken != JsonToken.START_OBJECT) { parser.skipChildren(); return emptyMap() }
    val result = linkedMapOf<String, LocalizedMedia>()
    while (parser.nextToken() == JsonToken.FIELD_NAME) {
        val locale = parser.currentName ?: ""
        parser.nextToken()
        if (result.size >= 128 || locale.length > 35 || parser.currentToken != JsonToken.START_OBJECT) {
            parser.skipChildren()
            continue
        }
        var video: String? = null
        val directories = linkedMapOf<String, List<String>>()
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            val field = parser.currentName ?: ""
            parser.nextToken()
            when {
                field == "video" -> video = readString(parser)?.let(scope::videoUrl)
                field in listOf("phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots", "tvScreenshots", "wearScreenshots") &&
                    parser.currentToken == JsonToken.START_ARRAY -> {
                    val urls = linkedSetOf<String>()
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        if (parser.currentToken == null) break
                        val filename = readString(parser)
                        if (urls.size < MAX_SCREENSHOTS) filename?.let { scope.screenshotFile(locale, field, it) }?.let(urls::add)
                    }
                    directories[field] = urls.toList()
                }
                else -> parser.skipChildren()
            }
        }
        val shots = listOf("phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots", "tvScreenshots", "wearScreenshots")
            .firstNotNullOfOrNull { directories[it]?.takeIf { urls -> urls.isNotEmpty() } }.orEmpty()
        if (shots.isNotEmpty() || video != null) result[locale.replace('_', '-')] = LocalizedMedia(shots, video)
    }
    return result
}

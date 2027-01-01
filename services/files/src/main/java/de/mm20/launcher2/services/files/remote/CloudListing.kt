package de.mm20.launcher2.services.files.remote

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Deterministic listing failures are not stale connections and must not be replayed automatically. */
internal class CloudListingException(message: String) : IOException(message)

internal const val CLOUD_JSON_MAX_BYTES = 8 * 1024 * 1024

internal data class CloudListingLimits(
    val maxPages: Int = 128,
    val maxEntries: Int = 50_000,
    val maxPageBytes: Int = CLOUD_JSON_MAX_BYTES,
    val maxTotalBytes: Int = 64 * 1024 * 1024,
    val maxCursorChars: Int = 16 * 1024,
    val maxDurationMillis: Long = 180_000L,
) {
    init {
        require(maxPages > 0 && maxEntries > 0 && maxPageBytes > 0 && maxTotalBytes > 0 && maxCursorChars > 0 && maxDurationMillis > 0)
    }
}

/** Per-list invocation only. A failure never returns or caches a truncated listing. */
internal class CloudListingBudget(
    private val limits: CloudListingLimits,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val started = nowMillis()

    private fun checkTime() {
        if (nowMillis() - started !in 0L until limits.maxDurationMillis) {
            throw CloudListingException("Cloud folder listing exceeded its safe time limit")
        }
    }
    private var pages = 0
    private var entries = 0
    private var bytes = 0
    private val seen = HashSet<String>()

    fun beginPage(): Int {
        checkTime()
        if (pages >= limits.maxPages || bytes >= limits.maxTotalBytes) {
            throw CloudListingException("Cloud folder listing exceeded its safe page or size limit")
        }
        pages++
        return minOf(limits.maxPageBytes, limits.maxTotalBytes - bytes)
    }

    fun recordBytes(count: Int) {
        checkTime()
        if (count < 0 || count > limits.maxTotalBytes - bytes) {
            throw CloudListingException("Cloud folder listing exceeded its safe size limit")
        }
        bytes += count
    }

    fun entries(page: JSONObject, field: String): JSONArray {
        checkTime()
        val array = page.optJSONArray(field)
            ?: throw CloudListingException("Cloud service returned an invalid folder listing")
        val count = array.length()
        if (count > limits.maxEntries - entries) {
            throw CloudListingException("Cloud folder listing exceeded its safe entry limit")
        }
        entries += count
        return array
    }

    fun next(value: String): String {
        checkTime()
        if (value.isBlank() || value.length > limits.maxCursorChars || !seen.add(value)) {
            throw CloudListingException("Cloud service returned an invalid or repeated continuation")
        }
        return value
    }

    fun optionalToken(page: JSONObject, field: String): String? {
        if (!page.has(field) || page.isNull(field)) return null
        return page.opt(field) as? String
            ?: throw CloudListingException("Cloud service returned an invalid continuation")
    }
}

/** A Graph continuation is an opaque URL, never a new authority or credential-bearing URL. */
internal fun trustedGraphLink(value: String): HttpUrl {
    val authority = value.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
    val parsed = if (value.length <= 16 * 1024 && value == value.trim() &&
        value.startsWith("https://", ignoreCase = true) && '@' !in authority &&
        value.none { it.isISOControl() || it == '\\' }
    ) value.toHttpUrlOrNull() else null
    if (parsed == null || parsed.scheme != "https" || parsed.host != "graph.microsoft.com" ||
        parsed.port != 443 || parsed.encodedUsername.isNotEmpty() || parsed.encodedPassword.isNotEmpty() ||
        parsed.fragment != null || !parsed.encodedPath.startsWith("/v1.0/") ||
        !parsed.encodedPath.endsWith("/children")
    ) {
        // Never include the rejected address or cursor in exception messages.
        throw CloudListingException("Cloud service returned an untrusted continuation address")
    }
    return parsed
}

internal inline fun <T> parseCloudListing(block: () -> T): T = try {
    block()
} catch (_: JSONException) {
    throw CloudListingException("Cloud service returned invalid folder metadata")
}

internal data class CloudJson(val value: JSONObject, val bytes: Int)

/**
 * Bound the actual decompressed stream, including unknown/chunked lengths. The caller owns the
 * HTTP response and closes it even on failure. Do not retain potentially sensitive raw bodies
 * in errors or fall back to an apparently empty folder.
 */
internal fun readCloudJson(body: ResponseBody?, maxBytes: Int = CLOUD_JSON_MAX_BYTES): CloudJson {
    require(maxBytes > 0 && maxBytes < Int.MAX_VALUE)
    if (body == null) return CloudJson(JSONObject(), 0)
    val length = body.contentLength()
    if (length > maxBytes) throw CloudListingException("Cloud service response exceeded its safe size limit")
    val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
    val buffer = ByteArray(8192)
    body.byteStream().use { input ->
        while (true) {
            // Read no more than one byte past the budget to distinguish EOF from a truncated body.
            val remaining = maxBytes - output.size()
            val read = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (read < 0) break
            if (read == 0) throw CloudListingException("Cloud service returned an unreadable response")
            if (read > remaining) throw CloudListingException("Cloud service response exceeded its safe size limit")
            output.write(buffer, 0, read)
        }
    }
    val raw = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(output.toByteArray())).toString().removePrefix("\uFEFF")
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw CloudListingException("Cloud service returned invalid JSON")
    }
    if (raw.isBlank()) return CloudJson(JSONObject(), output.size())
    // Android JSONObject parses recursively. Reject excessive nesting and non-JSON quoting
    // or comments outside strings before invoking it; no hidden recursion through comments.
    var depth = 0
    var quoted = false
    var escaped = false
    for (c in raw) {
        if (c < ' ' && (quoted || c !in "\r\n\t")) {
            throw CloudListingException("Cloud service returned invalid JSON")
        }
        if (quoted) {
            if (escaped) escaped = false
            else if (c == '\\') escaped = true
            else if (c == '"') quoted = false
        } else when (c) {
            '"' -> quoted = true
            '{', '[' -> if (++depth > 64) throw CloudListingException("Cloud service returned deeply nested JSON")
            '}', ']' -> if (--depth < 0) throw CloudListingException("Cloud service returned invalid JSON")
            '\'', '/', '#' -> throw CloudListingException("Cloud service returned invalid JSON")
        }
    }
    if (quoted || depth != 0) throw CloudListingException("Cloud service returned invalid JSON")
    val parsed = try {
        val tokenizer = JSONTokener(raw)
        val value = tokenizer.nextValue() as? JSONObject
            ?: throw CloudListingException("Cloud service returned invalid JSON")
        if (tokenizer.nextClean() != '\u0000') throw CloudListingException("Cloud service returned invalid JSON")
        value
    } catch (_: JSONException) {
        throw CloudListingException("Cloud service returned invalid JSON")
    }
    return CloudJson(parsed, output.size())
}

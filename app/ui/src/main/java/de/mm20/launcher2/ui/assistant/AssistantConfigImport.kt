package de.mm20.launcher2.ui.assistant

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal data class ImportedAssistantConfig(
    val order: List<String>,
    val pinned: Set<String>,
    val hidden: Set<String>,
    val modes: Map<String, String>,
    val custom: Set<String>,
)

/** Bounded, all-or-nothing parser for the chooser's own exported config. */
internal object AssistantConfigImport {
    internal const val MAX_BYTES = 256 * 1024
    private const val MAX_PACKAGES = 512
    private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val fields = setOf("order", "pinned", "hidden", "custom", "modes", "directLaunchLast")
    private val launchModes = setOf("voice", "assist", "app")

    fun read(input: InputStream, ownPackage: String): ImportedAssistantConfig {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) {
                val one = input.read()
                if (one < 0) break
                require(bytes.size() < MAX_BYTES)
                bytes.write(one)
                continue
            }
            require(count <= MAX_BYTES - bytes.size())
            bytes.write(buffer, 0, count)
        }
        val text = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        // The exported schema has a root object and one level of arrays/maps.
        // Bound nesting before invoking the platform's recursive JSON parser.
        var depth = 0
        var quoted = false
        var escaped = false
        for (c in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 2) }
                '}', ']' -> { depth--; require(depth >= 0) }
                // Do not let Android JSONTokener's comment/single-quote extensions
                // hide structural brackets from the depth check.
                '/', '#', '\'' -> error("Invalid JSON token")
                else -> require(c >= ' ' || c == '\t' || c == '\r' || c == '\n')
            }
        }
        require(depth == 0 && !quoted && !escaped)
        val tokener = JSONTokener(text)
        val json = tokener.nextValue() as? JSONObject ?: error("Expected config object")
        require(tokener.nextClean() == '\u0000')
        // A random/malformed JSON object must not silently clear the saved config.
        require(json.keys().asSequence().toSet() == fields)
        require(json.get("directLaunchLast") is Boolean)
        // The exported flag is type-checked but deliberately not applied: local opt-in only.
        fun packageName(value: Any?): String {
            val pkg = value as? String ?: error("Expected package name")
            require(pkg.length in 1..255 && packagePattern.matches(pkg) && pkg != ownPackage)
            return pkg
        }
        fun packages(key: String): List<String> {
            val arr = json.get(key) as? JSONArray ?: error("Expected package array")
            require(arr.length() <= MAX_PACKAGES)
            return List(arr.length()) { packageName(arr.get(it)) }.distinct()
        }
        val modes = json.get("modes") as? JSONObject ?: error("Expected modes object")
        require(modes.length() <= MAX_PACKAGES)
        val checkedModes = modes.keys().asSequence().associate { key ->
            val mode = modes.get(key) as? String ?: error("Expected launch mode")
            require(mode in launchModes)
            packageName(key) to mode
        }
        return ImportedAssistantConfig(
            order = packages("order"),
            pinned = packages("pinned").toSet(),
            hidden = packages("hidden").toSet(),
            modes = checkedModes,
            custom = packages("custom").toSet(),
        )
    }
}

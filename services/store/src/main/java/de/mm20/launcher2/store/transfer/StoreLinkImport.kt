package de.mm20.launcher2.store.transfer

import org.json.JSONArray
import org.json.JSONObject

/** A locally validated import awaiting explicit consent. No repository or network work happens here. */
data class StoreLinkImport(val json: String, val apps: List<ImportedApp>, val unsupported: Int) {
    companion object {
        fun preview(decodedPayload: String, multiple: Boolean): StoreLinkImport? = runCatching {
            require(decodedPayload.length <= 64 * 1024) { "App link too large" }
            val array = if (multiple) JSONArray(decodedPayload) else JSONArray().put(JSONObject(decodedPayload))
            require(array.length() in 1..100) { "Invalid app link count" }
            val wrapped = JSONObject().put("apps", array).toString()
            val (apps, unsupported) = ObtainiumTransfer.parse(wrapped)
            if (apps.isEmpty()) null else StoreLinkImport(wrapped, apps, unsupported)
        }.getOrNull()
    }
}

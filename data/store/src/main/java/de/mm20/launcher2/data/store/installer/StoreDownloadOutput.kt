package de.mm20.launcher2.data.store.installer

import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject

/** Truncate old bytes before recording a new validator for a full response. */
internal fun openDownloadOutput(partial: File, metadata: File, append: Boolean, validator: String): FileOutputStream {
    val output = FileOutputStream(partial, append)
    try {
        metadata.writeText(JSONObject().put("validator", validator).toString())
        return output
    } catch (error: Throwable) {
        runCatching { output.close() }
        throw error
    }
}

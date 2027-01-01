package de.mm20.launcher2.network.api

import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Minimal Nextcloud Notes API client (basic auth, JSON bodies), extracted
 * from the notes sync UI so OkHttp stays behind :services:network
 * (stage 3 of docs/dev-notes/app-ui-split-plan.md). All calls are blocking;
 * callers run them on an IO dispatcher.
 */
class NextcloudNotesClient(
    serverUrl: String,
    private val user: String,
    private val password: String,
) {
    private val http = OkHttpClient()
    private val base = serverUrl.trimEnd('/') + "/index.php/apps/notes/api/v1/notes"
    private val json = "application/json".toMediaType()

    private fun request(url: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", Credentials.basic(user, password))

    /** All notes as a JSON array string; throws on a non-success status. */
    fun listNotes(): String = http.newCall(request(base).build()).execute().use {
        if (!it.isSuccessful) error("Nextcloud ${it.code}")
        it.body?.string() ?: error("Nextcloud ${it.code}: empty body")
    }

    /** True when the note is gone on the server (deleted or already absent). */
    fun deleteNote(id: String): Boolean =
        http.newCall(request("$base/$id").delete().build()).execute().use {
            it.isSuccessful || it.code == 404
        }

    /** Creates a note; returns the created note JSON, or null on failure. */
    fun createNote(jsonBody: String): String? =
        http.newCall(request(base).post(jsonBody.toRequestBody(json)).build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }

    /** Updates a note; returns the updated note JSON, or null on failure. */
    fun updateNote(id: String, jsonBody: String): String? =
        http.newCall(request("$base/$id").put(jsonBody.toRequestBody(json)).build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
}

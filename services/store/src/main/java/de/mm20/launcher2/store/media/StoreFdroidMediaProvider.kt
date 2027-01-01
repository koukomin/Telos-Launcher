package de.mm20.launcher2.store.media

import de.mm20.launcher2.store.model.AppSource

/** Display-only media published by the selected F-Droid repository, not APK verification data. */
data class StoreFdroidMedia(
    val screenshots: List<String> = emptyList(),
    val videoUrl: String? = null,
)

interface StoreFdroidMediaProvider {
    suspend fun media(source: AppSource.FDroid, languageTag: String): StoreFdroidMedia

    /** Validated repository screenshot URLs extracted from an existing changelog. */
    fun fallbackScreenshots(source: AppSource.FDroid, candidates: List<String>): List<String>

    /** Bounded image bytes; null if unavailable. Never follows redirects or sends credentials. */
    suspend fun screenshot(source: AppSource.FDroid, url: String): ByteArray?
}

package de.mm20.launcher2.store.model

/** Read-only metadata from the source; not an authenticated or installable APK. */
data class ReleaseHistoryAsset(
    val name: String,
    val size: Long?,
    val reportedSha256: String?,
)

data class ReleaseHistoryEntry(
    /** Source-native release ID, independent of display version or asset naming. */
    val id: Long,
    val tag: String,
    val releaseUrl: String,
    val publishedAt: Long?,
    val prerelease: Boolean,
    val changelog: String?,
    /** Filename/ABI-filter match only; no APK inspection, hash or signer verification. */
    val matchingAsset: ReleaseHistoryAsset?,
)

data class ReleaseHistory(
    val entries: List<ReleaseHistoryEntry>,
    val fetchedAt: Long,
    /** More releases may exist beyond this intentionally bounded request. */
    val mayHaveMore: Boolean,
)

enum class ReleaseHistoryError {
    AccessOrRateLimit,
    NotAccessible,
    InvalidFilter,
    Unavailable,
}

sealed interface ReleaseHistoryResult {
    data object Unsupported : ReleaseHistoryResult
    data class Loaded(val history: ReleaseHistory, val cached: Boolean) : ReleaseHistoryResult
    data class Failed(val error: ReleaseHistoryError, val previous: ReleaseHistory? = null) : ReleaseHistoryResult
}

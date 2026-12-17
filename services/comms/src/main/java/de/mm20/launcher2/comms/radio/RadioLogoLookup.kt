package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Bounded, coalesced catalog lookups for missing or broken Radio Browser artwork. */
class RadioLogoLookup(private val nowMillis: () -> Long = System::currentTimeMillis) {
    private data class Cached(val url: String?, val expiresAt: Long)
    private val mutex = Mutex()
    private val cache = object : LinkedHashMap<String, Cached>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > 128
    }
    private val browserId = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

    /**
     * INVARIANT: Never send manually edited or imported station names to the directory implicitly.
     * Only accept the same station ID or the same stream and name from the directory.
     */
    suspend fun resolve(
        station: RadioStation,
        excludedUrls: Set<String> = emptySet(),
        search: suspend (String) -> List<RadioStation>,
    ): String? {
        if (!browserId.matches(station.id) || station.nameManuallySet || station.name.isBlank()) return null
        val key = "${station.id}\u0000${station.name}\u0000${station.streamUrl}\u0000${excludedUrls.sorted().joinToString("\u0000")}"
        return mutex.withLock {
            val now = nowMillis()
            cache[key]?.takeIf { it.expiresAt > now }?.let { return@withLock it.url }
            val result = try {
                search(station.name.trim().take(200)).firstOrNull {
                    it.faviconUrl !in excludedUrls && RadioLogoFallbacks.remoteLogo(it.faviconUrl) &&
                        RadioLogoFallbacks.sameStation(station, it)
                }?.faviconUrl
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            cache[key] = Cached(result, now + if (result == null) 30 * 60_000L else 6 * 60 * 60_000L)
            result
        }
    }
}

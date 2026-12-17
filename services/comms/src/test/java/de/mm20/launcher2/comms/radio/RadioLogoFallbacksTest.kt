package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioLogoFallbacksTest {
    private val legacyBestStream = URI("http", "best.live24.gr", "/best1222", null).toString()

    private fun station(id: String, name: String, stream: String, logo: String = "") =
        RadioStation(id = id, name = name, streamUrl = stream, faviconUrl = logo)

    @Test fun knownBestLogoUsesExactStreamIdentity() {
        val best = station("a", "Best 92.6", legacyBestStream)
        assertEquals("https://www.atticaradios.gr/content/images/covers/best-player.jpg", RadioLogoFallbacks.knownLogo(best))
        assertEquals(RadioLogoFallbacks.knownLogo(best), RadioLogoFallbacks.knownLogo(best.copy(streamUrl = "https://best.live24.gr/best1222")))
        assertNull(RadioLogoFallbacks.knownLogo(best.copy(streamUrl = "https://best.live24.gr.example/best1222")))
        assertNull(RadioLogoFallbacks.knownLogo(best.copy(streamUrl = "https://best.live24.gr/different")))
    }

    @Test fun missingImagesAreBorrowedOnlyFromTheSameStationAndStream() {
        val saved = station("a", "Best 92.6", legacyBestStream)
        val duplicate = station("b", "Best 92.6", "https://best.live24.gr/best1222", "https://example.org/best.png")
        val otherName = station("c", "Different station", "https://best.live24.gr/best1222")
        val otherStream = station("d", "Best 92.6", "https://example.org/another")
        val withOwnLogo = saved.copy(id = "e", faviconUrl = "https://example.org/custom.png")
        val result = RadioLogoFallbacks.fillMissing(listOf(saved, duplicate, otherName, otherStream, withOwnLogo))
        assertEquals(duplicate.faviconUrl, result[0].faviconUrl)
        assertTrue(result[2].faviconUrl.isEmpty())
        assertTrue(result[3].faviconUrl.isEmpty())
        assertEquals(withOwnLogo.faviconUrl, result[4].faviconUrl)
    }

    @Test fun queryDifferencesAndLocalImageUrisAreNotBorrowed() {
        val original = station("a", "Station", "https://radio.example/stream?channel=1")
        val other = station("b", "Station", "https://radio.example/stream?channel=2", "https://example.org/other.png")
        val local = station("c", "Station", "https://radio.example/stream?channel=1", "file:///private/image.png")
        assertEquals("", RadioLogoFallbacks.fillMissing(listOf(original, other, local)).first().faviconUrl)
    }

    @Test fun lookupCachesMatchesAndDoesNotSendCustomNames() = runBlocking {
        var requests = 0
        val lookup = RadioLogoLookup(nowMillis = { 1000L })
        val saved = station("1dc47f93-28b1-11e8-91bf-52543be04c81", "Best 92.6", legacyBestStream)
        val other = station("53b33ce1-9e9d-4d02-9c2b-3f5bb3ae56b2", "Best 92.6", "https://best.live24.gr/best1222", "https://example.org/best.png")
        suspend fun search(@Suppress("UNUSED_PARAMETER") query: String): List<RadioStation> {
            requests++
            return listOf(other)
        }
        assertEquals(other.faviconUrl, lookup.resolve(saved, search = ::search))
        assertEquals(other.faviconUrl, lookup.resolve(saved, search = ::search))
        assertNull(lookup.resolve(saved.copy(nameManuallySet = true), search = ::search))
        assertNull(lookup.resolve(saved.copy(id = "local-custom"), search = ::search))
        assertEquals(1, requests)
    }

    @Test fun failedImageIsSkippedWhenSearchingForAnAlternative() = runBlocking {
        val saved = station("1dc47f93-28b1-11e8-91bf-52543be04c81", "Best 92.6", legacyBestStream, "https://example.org/broken.png")
        val alternative = station("53b33ce1-9e9d-4d02-9c2b-3f5bb3ae56b2", "Best 92.6", "https://best.live24.gr/best1222", "https://example.org/working.png")
        val lookup = RadioLogoLookup(nowMillis = { 1000L })
        assertEquals(alternative.faviconUrl, lookup.resolve(saved, setOf(saved.faviconUrl)) { listOf(saved, alternative) })
    }
}

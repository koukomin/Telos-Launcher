package de.mm20.launcher2.ui.media.stremio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioStreamMetadataTest {

    @Test
    fun parseText_extractsSeedersSizeResolutionAndCached() {
        val sample = "Torrentio [RD+] 4K HDR DV\nViolent.Night.2022.2160p.REMUX\n👤 142 💾 4.25 GB ⚙️ RARBG"
        val meta = StremioStreamMetadata.parseText(sample)
        assertEquals(142, meta.seeders)
        assertEquals("4.25 GB", meta.sizeLabel)
        assertEquals("4K", meta.resolution)
        assertTrue(meta.hdr)
        assertTrue(meta.dolbyVision)
        assertTrue(meta.cached)
    }

    @Test
    fun parseText_extractsMbAndPlainSeeders() {
        val sample = "1080p S: 38 850 MiB ⚡"
        val meta = StremioStreamMetadata.parseText(sample)
        assertEquals(38, meta.seeders)
        assertEquals("850 MB", meta.sizeLabel)
        assertEquals("1080p", meta.resolution)
        assertTrue(meta.cached)
    }
}

package de.mm20.launcher2.weather

import de.mm20.launcher2.serialization.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WeatherPublicSourcesTest {
    @Test
    fun commonsRequiresAnAllowedLicenseCreditAndTrustedHosts() {
        fun page(title: String, license: String, artist: String, source: String) = CommonsPage(
            "File:$title", listOf(CommonsImage(
                "https://upload.wikimedia.org/wikipedia/commons/thumb/photo.jpg", source, "image/jpeg",
                mapOf("LicenseShortName" to CommonsMetadata(license), "Artist" to CommonsMetadata(artist)),
            )),
        )
        val trusted = "https://commons.wikimedia.org/wiki/File:Weather.jpg"
        val result = CommonsResponse(CommonsQuery(listOf(
            page("Weather.jpg", "CC BY-SA 4.0", "Author", trusted),
            page("Uncredited.jpg", "CC BY 4.0", "", "$trusted-2"),
            page("Restricted.jpg", "All rights reserved", "Author", "$trusted-3"),
            page("Other.jpg", "CC0", "", "https://commons.wikimedia.org.example/file"),
        ))).photos()
        assertEquals(listOf("Weather.jpg"), result.map { it.title })
        assertEquals("Author", result.single().artist)
    }

    @Test
    fun noaaFeedDistinguishesNoStormsAndIssuedAdvisories() {
        assertTrue(Json.Lenient.decodeFromString<WeatherStormFeed>("""{"activeStorms":[]}""").activeStorms.isEmpty())
        val item = Json.Lenient.decodeFromString<WeatherStormFeed>(
            """{"activeStorms":[{"id":"al132025","name":"Example","classification":"HU","additional":true}]}""",
        ).activeStorms.single()
        assertEquals("al132025", item.id)
        assertEquals("Example", item.name)
    }

    @Test
    fun noaaArchiveRejectsMembersOutsideItsRoot() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("../track.kml"))
            zip.write("<kml/>".toByteArray())
            zip.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) { parseNoaaStormTrack(bytes.toByteArray()) }
    }

    @Test
    fun noaaTrackUsesTheLongestLineAndUnwrapsCrossingTheDateLine() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("track.kml"))
            zip.write("""
                <kml><Document>
                <Placemark><Point><coordinates>50,40,0</coordinates></Point></Placemark>
                <LineString><coordinates>179,11,0 -179,12,0</coordinates></LineString>
                <LineString><coordinates>179,11,0 -179,12,0 -178,13,0 400,0,0</coordinates></LineString>
                </Document></kml>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }
        val points = parseNoaaStormTrack(bytes.toByteArray())
        assertEquals(listOf(11.0, 12.0, 13.0), points.map { it.latitude })
        assertEquals(listOf(179.0, 181.0, 182.0), unwrapTrackLongitudes(points))
    }
}

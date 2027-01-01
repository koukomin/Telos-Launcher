package de.mm20.launcher2.data.store.media

import de.mm20.launcher2.store.model.AppSource
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class FDroidMediaMetadataTest {
    private val source = AppSource.FDroid("org.fdroid.fdroid")
    private val scope = requireNotNull(FDroidMediaScope.from(source))
    private val screenshot = "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/01-latest.png"

    @Test fun officialPageUsesOnlyPublishedScreenshotSlidesAndVideoLink() {
        // The F-Droid package site renders exactly these classes and package-local paths.
        val html = """
            <img class="package-icon" src="https://f-droid.org/repo/org.fdroid.fdroid/en-US/icon.png" />
            <li class="js_slide screenshot"><img src="$screenshot" alt="app screenshot" /></li>
            <li class="js_slide screenshot"><img src="$screenshot" /></li>
            <li class="js_slide screenshot"><img src="https://f-droid.org/repo/org.other.app/en-US/phoneScreenshots/1.png" /></li>
            <li class="js_slide screenshot"><img src="https://unrelated.example.com/1.png" /></li>
            <li class="package-link" id="video"><a href="https://youtu.be/AbCdEf12345?si=tracking">Video</a></li>
            <!-- <li class="js_slide screenshot"><img src="https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/fake.png" /></li> -->
        """.trimIndent()
        val media = parseOfficialFdroidMedia(html, scope)
        assertEquals(listOf(screenshot), media.screenshots)
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345", media.videoUrl)
        assertTrue(parseOfficialFdroidMedia("<img src='$screenshot'>", scope).screenshots.isEmpty())
    }

    @Test fun repositoryScopeRejectsUnsafeUrlsAndMismatchedPackages() {
        val invalid = listOf(
            URI("http", "f-droid.org", "/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.png", null).toString(),
            "https://f-droid.org.evil.example.com/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.png",
            "https://evil.example.com@f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.png",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/../icon.png",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/%2e%2e.png",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/%2F1.png",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.png?q=1",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.svg",
            "https://f-droid.org/repo/org.fdroid.fdroid/en-US/icon.png",
            "https://f-droid.org:8443/repo/org.fdroid.fdroid/en-US/phoneScreenshots/1.png",
            "https://f-droid.org/repo/org.other.app/en-US/phoneScreenshots/1.png",
        )
        invalid.forEach { assertNull(it, scope.screenshotUrl(it)) }
        assertEquals(screenshot, scope.screenshotUrl(screenshot))
        assertNull(FDroidMediaScope.from(AppSource.FDroid("org.app", "https://127.0.0.1/repo")))
        assertNull(FDroidMediaScope.from(AppSource.FDroid("org.app", "https://private.local/repo")))
        assertNull(FDroidMediaScope.from(AppSource.FDroid("org.app", "https://repo.example.com/../repo")))
        assertNull(FDroidMediaScope.from(AppSource.FDroid("org.app", "https://repo.example.com/repo?q=1")))
        assertNull(FDroidMediaScope.from(AppSource.FDroid("org.app/../../other")))
        assertNull(scope.videoUrl("https://unrelated.example.com/embed/1"))
        assertNull(scope.videoUrl("https://www.youtube.com/redirect?q=evil"))
    }

    @Test fun indexV1UsesMatchingPackageAndPreferredLocalizedFilenames() {
        val custom = requireNotNull(FDroidMediaScope.from(AppSource.FDroid(
            "org.app", "https://repo.example.com/fdroid/repo"
        )))
        // Actual index-v1 structure: filename lists under apps[].localized[locale].
        val index = """
          {"repo": {"name": "fixture"},"apps":[
            {"packageName":"other.app","localized":{"el":{"phoneScreenshots":["other.png"]}}},
            {"localized":{
               "en-US":{"phoneScreenshots":["one.png","two.jpg"]},
               "el":{"phoneScreenshots":["greek.png","../unsafe.png","greek.png","https://unrelated.example.com/1.png"],
                     "video":"https://www.youtube.com/watch?v=AbCdEf12345"},
               "de":{"sevenInchScreenshots":["tablet.jpg"]}
            },"packageName":"org.app"},
            {"packageName":"later.app","localized":{"en-US":{"phoneScreenshots":["later.png"]}}}
          ],"packages":{}}
        """.trimIndent()
        val greek = parseFdroidIndexMedia(index.byteInputStream(), custom, "org.app", "el-GR")
        assertEquals(listOf("https://repo.example.com/fdroid/repo/org.app/el/phoneScreenshots/greek.png"), greek.screenshots)
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345", greek.videoUrl)
        val english = parseFdroidIndexMedia(index.byteInputStream(), custom, "org.app", "zz")
        assertEquals(2, english.screenshots.size)
        assertTrue(english.screenshots.all { "/en-US/phoneScreenshots/" in it })
        val tablet = parseFdroidIndexMedia(index.byteInputStream(), custom, "org.app", "de-DE")
        assertEquals(listOf("https://repo.example.com/fdroid/repo/org.app/de/sevenInchScreenshots/tablet.jpg"), tablet.screenshots)
        assertTrue(parseFdroidIndexMedia(index.byteInputStream(), custom, "missing.app", "en").screenshots.isEmpty())
    }

    @Test fun capsGalleryAndRejectsDirectoryEscapes() {
        val custom = requireNotNull(FDroidMediaScope.from(AppSource.FDroid("org.app", "https://repo.example.com/repo")))
        val names = (1..50).joinToString(",") { "\"$it.png\"" }
        val index = """{"apps":[{"packageName":"org.app","localized":{"en-US":{"phoneScreenshots":[$names]}}}]}"""
        assertEquals(MAX_SCREENSHOTS, parseFdroidIndexMedia(index.byteInputStream(), custom, "org.app", "en-US").screenshots.size)
        assertNull(custom.screenshotFile("../en", "phoneScreenshots", "1.png"))
        assertNull(custom.screenshotFile("en", "../phoneScreenshots", "1.png"))
        assertNull(custom.screenshotFile("en", "phoneScreenshots", "a%2fb.png"))
    }
}

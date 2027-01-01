package de.mm20.launcher2.comms.youtube

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class YouTubeAccountInfoParserTest {
    @Test fun parsesMusicAccountMenuHeader() {
        val body = """
            {
              "actions": [
                {
                  "openPopupAction": {
                    "popup": {
                      "multiPageMenuRenderer": {
                        "header": {
                          "activeAccountHeaderRenderer": {
                            "accountName": {
                              "runs": [
                                {
                                  "text": "Example Creator"
                                }
                              ]
                            },
                            "channelHandle": {
                              "simpleText": "@examplecreator"
                            },
                            "email": {
                              "simpleText": "creator@example.invalid"
                            },
                            "accountPhoto": {
                              "thumbnails": [
                                {
                                  "url": "https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj",
                                  "width": 88,
                                  "height": 88
                                },
                                {
                                  "url": "//yt3.ggpht.com/abc=s176-c-k-c0x00ffffff-no-rj",
                                  "width": 176,
                                  "height": 176
                                }
                              ]
                            }
                          }
                        }
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()
        val info = YouTubeAccountInfoParser.parse(body)
        assertEquals("Example Creator", info?.name)
        assertEquals("@examplecreator", info?.handle)
        assertEquals("creator@example.invalid", info?.email)
        assertEquals("EC", info?.initials)
        assertEquals("https://yt3.ggpht.com/abc=s176-c-k-c0x00ffffff-no-rj", info?.avatarUrl)
    }

    @Test fun brandAccountWithoutPhotoFallsBackToInitials() {
        val body = """{"header":{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Telos Channel"}}}}"""
        val info = YouTubeAccountInfoParser.parse(body)
        assertEquals("Telos Channel", info?.name)
        assertNull(info?.avatarUrl)
        assertEquals("TC", info?.initials)
    }

    @Test fun signedOutOrGarbageReturnsNull() {
        assertNull(YouTubeAccountInfoParser.parse("""{"actions":[]}"""))
        assertNull(YouTubeAccountInfoParser.parse("not json"))
        assertNull(YouTubeAccountInfoParser.parse(""))
    }

    @Test fun upgradesSmallHttpsAvatarUrl() {
        assertEquals(
            "https://yt3.googleusercontent.com/xyz=s176-c-k-c0x00ffffff-no-rj",
            YouTubeAccountInfoParser.upgradeAvatarUrl("https://yt3.googleusercontent.com/xyz=s48-c-k-c0x00ffffff-no-rj"),
        )
    }

    @Test fun refusesCleartextOrUnsafeAvatarOrigins() {
        // Construct a cleartext URI in-memory to test rejection. No network request.
        val cleartext = URI("http", "yt3.googleusercontent.com", "/avatar=s48", null).toString()
        assertNull(YouTubeAccountInfoParser.upgradeAvatarUrl(cleartext))
        for (invalid in listOf(
            "https://example.invalid/avatar",
            "https://yt3.ggpht.com.example.invalid/avatar",
            "https://yt3.ggpht.com@example.invalid/avatar",
            "https://yt3.ggpht.com:444/avatar",
            "content://example.provider/private",
            "file:///private/avatar",
            "data:image/png;base64,AAAA",
        )) {
            assertNull(YouTubeAccountInfoParser.upgradeAvatarUrl(invalid))
            assertNull(YouTubeAccountInfo("Example", null, null, invalid).safeAvatarUrl)
        }
    }

    @Test fun ranksOnlyTrustedThumbnails() {
        val body = """{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Brand Channel"},"accountPhoto":{"thumbnails":[{"url":"https://yt3.googleusercontent.com/safe=s48","width":48},{"url":"https://example.invalid/track","width":1024},{"url":"content://example.provider/private","width":4096}]}}}"""
        val info = YouTubeAccountInfoParser.parse(body)
        assertEquals("Brand Channel", info?.name)
        assertEquals("https://yt3.googleusercontent.com/safe=s176-c-k-c0x00ffffff-no-rj", info?.avatarUrl)
    }

    @Test fun initialsKeepSupplementaryUnicodeIntact() {
        assertEquals("🎵T", YouTubeAccountInfo("🎵 Telos", null, null, null).initials)
    }

    @Test fun privateCacheWritesRequireCurrentRevision() {
        val revision = YouTubeAccountManager.sessionRevision.value
        var writes = 0
        assertFalse(YouTubeAccountManager.runForSession(revision + 1) { writes++ })
        assertEquals(0, writes)
        assertTrue(YouTubeAccountManager.runForSession(revision) { writes++ })
        assertEquals(1, writes)
    }
}

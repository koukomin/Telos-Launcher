package de.mm20.launcher2.comms.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeAccountInfoParserTest {
    @Test fun parsesMusicAccountMenuHeader() {
        val body = """
            {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":
            {"activeAccountHeaderRenderer":{
              "accountName":{"runs":[{"text":"Dimitris K"}]},
              "channelHandle":{"simpleText":"@dimitrisk"},
              "email":{"simpleText":"user@example.com"},
              "accountPhoto":{"thumbnails":[
                {"url":"https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj","width":88,"height":88},
                {"url":"//yt3.ggpht.com/abc=s176-c-k-c0x00ffffff-no-rj","width":176,"height":176}
              ]}
            }}}}}}}]}
        """.trimIndent()
        val info = YouTubeAccountInfoParser.parse(body)
        assertEquals("Dimitris K", info?.name)
        assertEquals("@dimitrisk", info?.handle)
        assertEquals("DK", info?.initials)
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

    @Test fun upgradesSmallAvatarUrl() {
        assertEquals(
            "https://yt3.googleusercontent.com/xyz=s176-c-k-c0x00ffffff-no-rj",
            YouTubeAccountInfoParser.upgradeAvatarUrl("http://yt3.googleusercontent.com/xyz=s48-c-k-c0x00ffffff-no-rj"),
        )
    }
}

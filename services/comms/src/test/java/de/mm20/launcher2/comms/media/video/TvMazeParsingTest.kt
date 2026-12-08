package de.mm20.launcher2.comms.media.video

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TvMazeParsingTest {

    @Test
    fun testTvMazeShowAndEpisodeParsing() {
        val sampleJson = "{" +
                "\"id\": 169," +
                "\"name\": \"Breaking Bad\"," +
                "\"summary\": \"<p>A high school chemistry teacher diagnosed with inoperable lung cancer.</p>\"," +
                "\"premiered\": \"2008-01-20\"," +
                "\"rating\": { \"average\": 9.5 }," +
                "\"image\": {" +
                "\"medium\": \"https://static.tvmaze.com/uploads/images/medium_portrait/0/2400.jpg\"," +
                "\"original\": \"https://static.tvmaze.com/uploads/images/original_untouched/0/2400.jpg\"" +
                "}," +
                "\"_embedded\": {" +
                "\"episodes\": [" +
                "{" +
                "\"id\": 12241," +
                "\"name\": \"Pilot\"," +
                "\"season\": 1," +
                "\"number\": 1," +
                "\"summary\": \"<p>When an unassuming high school chemistry teacher is diagnosed with terminal cancer...</p>\"" +
                "}" +
                "]" +
                "}" +
                "}"

        val show = JSONObject(sampleJson)
        val name = show.optString("name")
        val summary = show.optString("summary").replace("<p>", "").replace("</p>", "").trim()
        val ratingObj = show.optJSONObject("rating")
        val rating = ratingObj?.optDouble("average") ?: 0.0
        val imageObj = show.optJSONObject("image")
        val poster = imageObj?.optString("original")

        assertEquals("Breaking Bad", name)
        assertEquals("A high school chemistry teacher diagnosed with inoperable lung cancer.", summary)
        assertEquals(9.5, rating, 0.01)
        assertNotNull(poster)

        val embedded = show.optJSONObject("_embedded")
        val episodes = embedded?.optJSONArray("episodes")
        assertNotNull(episodes)
        assertEquals(1, episodes!!.length())
        val ep1 = episodes.getJSONObject(0)
        assertEquals("Pilot", ep1.getString("name"))
        assertEquals(1, ep1.getInt("season"))
        assertEquals(1, ep1.getInt("number"))
    }
}

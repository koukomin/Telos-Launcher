package de.mm20.launcher2.services.files.remote

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudClientsPaginationTest {
    @get:Rule val temp = TemporaryFolder()

    private class Body(text: String, private val declaredLength: Long = -1L) : ResponseBody() {
        private val data = Buffer().writeUtf8(text)
        var closed = false
        var readBytes = 0L
        private val input = object : ForwardingSource(data) {
            override fun read(sink: Buffer, byteCount: Long): Long =
                super.read(sink, byteCount).also { if (it > 0) readBytes += it }
            override fun close() { closed = true; super.close() }
        }.buffer()
        override fun contentType(): MediaType = "application/json".toMediaType()
        override fun contentLength(): Long = declaredLength
        override fun source(): BufferedSource = input
    }

    private data class Reply(val body: Body, val code: Int = 200, val location: String? = null)
    private fun reply(text: String) = Reply(Body(text))

    private class Transport(vararg replies: Reply) {
        val requests = mutableListOf<Request>()
        val provided = replies.toList()
        var tokenCalls = 0
        val token: () -> String = { tokenCalls++; "unit-test-only-token" }
        val http: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val index = requests.size
            requests += request
            check(index < provided.size) { "Unexpected request" }
            val reply = provided[index]
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(reply.code).message(if (reply.code == 200) "OK" else "Rejected")
                .body(reply.body).apply { reply.location?.let { header("Location", it) } }.build()
        }.build()

        fun assertOnlyRequests(count: Int) {
            assertEquals(count, requests.size)
            assertEquals(count, tokenCalls)
            assertTrue(requests.all { it.header("Authorization") == "Bearer unit-test-only-token" })
            assertTrue(provided.take(count).all { it.body.closed })
        }
    }

    private fun dropbox(t: Transport, limits: CloudListingLimits = CloudListingLimits()) =
        DropboxClient(t.token, temp.root, t.http, limits)
    private fun graph(t: Transport, limits: CloudListingLimits = CloudListingLimits()) =
        OneDriveClient(t.token, temp.root, t.http, limits)
    private fun drive(t: Transport, limits: CloudListingLimits = CloudListingLimits()) =
        GoogleDriveClient(t.token, temp.root, t.http, limits)

    private fun rejected(block: () -> Unit): CloudListingException {
        try {
            block()
            fail("Expected listing failure")
        } catch (failure: CloudListingException) {
            return failure
        }
        error("Unreachable")
    }

    private fun bodyJson(request: Request): JSONObject {
        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        return JSONObject(buffer.readUtf8())
    }

    @Test fun dropboxFollowsHasMoreEvenAcrossEmptyPage() {
        val t = Transport(
            reply("""{"entries":[{".tag":"folder","name":"Folder","path_display":"/Folder"}],"has_more":true,"cursor":"a+b/c%"}"""),
            reply("""{"entries":[],"has_more":true,"cursor":"second"}"""),
            reply("""{"entries":[{".tag":"file","name":"file","path_display":"/file","size":12,"server_modified":"2027-01-01T10:00:00Z"}],"has_more":false}"""),
        )
        dropbox(t).use { client ->
            val rows = client.list("/")
            assertEquals(listOf("Folder", "file"), rows.map { it.name })
            assertTrue(rows[0].isDir)
            assertEquals(12L, rows[1].size)
            assertTrue(rows[1].modified > 0)
        }
        t.assertOnlyRequests(3)
        assertEquals("/2/files/list_folder", t.requests[0].url.encodedPath)
        assertEquals("/2/files/list_folder/continue", t.requests[1].url.encodedPath)
        assertEquals("a+b/c%", bodyJson(t.requests[1]).getString("cursor"))
        assertEquals("second", bodyJson(t.requests[2]).getString("cursor"))
        assertTrue(t.requests.all { it.method == "POST" && it.url.host == "api.dropboxapi.com" })
    }

    @Test fun dropboxRepeatedCursorFailsInsteadOfReturningPartialRows() {
        val t = Transport(
            reply("""{"entries":[],"has_more":true,"cursor":"abc"}"""),
            reply("""{"entries":[],"has_more":true,"cursor":"def"}"""),
            reply("""{"entries":[],"has_more":true,"cursor":"abc"}"""),
        )
        dropbox(t).use { rejected { it.list("/") } }
        t.assertOnlyRequests(3)
    }

    @Test fun dropboxMissingOrMalformedContinuationNeverPretendsToFinish() {
        for (page in listOf(
            """{"entries":[]}""",
            """{"entries":[],"has_more":"false"}""",
            """{"entries":[],"has_more":true}""",
            """{"entries":[],"has_more":true,"cursor":7}""",
            """{"entries":[],"has_more":true,"cursor":""}""",
        )) {
            val t = Transport(reply(page))
            dropbox(t).use { rejected { it.list("/") } }
            t.assertOnlyRequests(1)
        }
    }

    @Test fun graphUsesExactTrustedContinuationAndKeepsOpaqueQuery() {
        val next = "https://graph.microsoft.com/v1.0/drives/d/items/i/children?\$skiptoken=a%2Bb%2Fc%252F&\$top=500"
        val t = Transport(
            reply(JSONObject().put("value", org.json.JSONArray()).put("@odata.nextLink", next).toString()),
            reply("""{"value":[{"name":"note","size":7,"lastModifiedDateTime":"2027-01-01T10:00:00.123Z"}]}"""),
        )
        graph(t).use { assertEquals("note", it.list("/").single().name) }
        t.assertOnlyRequests(2)
        assertEquals(next, t.requests[1].url.toString())
        assertEquals("a+b/c%2F", t.requests[1].url.queryParameter("\$skiptoken"))
    }

    @Test fun graphRejectsHostSchemePortCredentialsPathAndFragmentBeforeGettingToken() {
        for (link in listOf(
            "https://attacker.invalid/v1.0/me/drive/root/children",
            java.net.URI("http", "graph.microsoft.com", "/v1.0/me/drive/root/children", null).toString(),
            "https://graph.microsoft.com.attacker.invalid/v1.0/me/drive/root/children",
            "https://graph.microsoft.com@attacker.invalid/v1.0/me/drive/root/children",
            "https://user:secret@graph.microsoft.com/v1.0/me/drive/root/children",
            "https://@graph.microsoft.com/v1.0/me/drive/root/children",
            "https://graph.microsoft.com:444/v1.0/me/drive/root/children",
            "https://graph.microsoft.com/v1.0/me/drive/root/children#fragment",
            "/v1.0/me/drive/root/children",
            "https://graph.microsoft.com/v1.0/me/drive/root/content",
            "https://graph.microsoft.com/beta/me/drive/root/children",
            "https://graph.microsoft.com/v1.0/me/drive/root/children\\anything",
            " https://graph.microsoft.com/v1.0/me/drive/root/children",
        )) {
            val t = Transport(reply(JSONObject().put("value", org.json.JSONArray()).put("@odata.nextLink", link).toString()))
            graph(t).use {
                val failure = rejected { it.list("/") }
                assertFalse(failure.message.orEmpty().contains(link))
                assertFalse(failure.message.orEmpty().contains("secret"))
            }
            t.assertOnlyRequests(1)
        }
    }

    @Test fun graphRejectsRepeatOfFirstPageAndRedirectWithoutFollowing() {
        val first = "https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=500"
        val repeat = Transport(reply(JSONObject().put("value", org.json.JSONArray()).put("@odata.nextLink", first).toString()))
        graph(repeat).use { rejected { it.list("/") } }
        repeat.assertOnlyRequests(1)
        val redirect = Transport(Reply(Body(""), 302, "https://attacker.invalid/redirect"))
        graph(redirect).use { rejected { it.list("/") } }
        redirect.assertOnlyRequests(1)
    }

    @Test fun driveFollowsOpaquePageTokenAcrossEmptyPageAndHandlesExportNames() {
        val raw = "a+b/c%2F=&"
        val t = Transport(
            reply(JSONObject().put("files", org.json.JSONArray()).put("nextPageToken", raw).toString()),
            reply("""{"files":[{"id":"doc","name":"Report","mimeType":"application/vnd.google-apps.document","modifiedTime":"2027-01-01T12:00:00.000Z"}],"nextPageToken":"final"}"""),
            reply("""{"files":[{"id":"folder","name":"Archive","mimeType":"application/vnd.google-apps.folder"}]}"""),
        )
        drive(t).use { assertEquals(listOf("Report.pdf", "Archive"), it.list("/").map { row -> row.name }) }
        t.assertOnlyRequests(3)
        assertEquals(raw, t.requests[1].url.queryParameter("pageToken"))
        assertEquals("final", t.requests[2].url.queryParameter("pageToken"))
        assertTrue(t.requests.all { it.url.host == "www.googleapis.com" && it.url.queryParameter("q") == "'root' in parents and trashed=false" })
    }

    @Test fun driveRepeatedTokenAndIncompleteSearchFailVisibly() {
        val repeat = Transport(reply("""{"files":[],"nextPageToken":"same"}"""), reply("""{"files":[],"nextPageToken":"same"}"""))
        drive(repeat).use { rejected { it.list("/") } }
        repeat.assertOnlyRequests(2)
        val incomplete = Transport(reply("""{"files":[],"incompleteSearch":true}"""))
        drive(incomplete).use { rejected { it.list("/") } }
        incomplete.assertOnlyRequests(1)
    }

    @Test fun boundsPageCountAndEntryCountBeforeReturningPartialListing() {
        val repeated = Transport(reply("""{"entries":[],"has_more":true,"cursor":"one"}"""), reply("""{"entries":[],"has_more":true,"cursor":"two"}"""))
        dropbox(repeated, CloudListingLimits(maxPages = 2)).use { rejected { it.list("/") } }
        repeated.assertOnlyRequests(2)
        val entry = Transport(reply("""{"value":[{"name":"one"},{"name":"two"}]}"""))
        graph(entry, CloudListingLimits(maxEntries = 1)).use { rejected { it.list("/") } }
        entry.assertOnlyRequests(1)
    }

    @Test fun oversizedDeclaredAndChunkedBodiesCloseWithoutReadingWholeResponse() {
        val declared = Body("ignored", 10_000)
        val unknown = Body(" ".repeat(20_000))
        for (body in listOf(declared, unknown)) {
            val t = Transport(Reply(body))
            graph(t, CloudListingLimits(maxPageBytes = 64)).use { rejected { it.list("/") } }
            t.assertOnlyRequests(1)
            assertTrue(body.readBytes < 20_000)
        }
        assertEquals(0L, declared.readBytes)
    }

    @Test fun cumulativeBytesAndTokenLengthAreBounded() {
        val first = """{"files":[],"nextPageToken":"x"}"""
        val second = """{"files":[{"id":"x","name":"y","mimeType":"application/octet-stream"}]}"""
        val t = Transport(reply(first), reply(second))
        drive(t, CloudListingLimits(maxTotalBytes = first.length + second.length - 1)).use { rejected { it.list("/") } }
        t.assertOnlyRequests(2)
        val token = Transport(reply("""{"entries":[],"has_more":true,"cursor":"12345"}"""))
        dropbox(token, CloudListingLimits(maxCursorChars = 4)).use { rejected { it.list("/") } }
        token.assertOnlyRequests(1)
    }

    @Test fun parserRejectsMissingArrayAndMalformedOrDeepJsonAndClosesBodies() {
        for (text in listOf(
            "{}",
            "{\"value\":[]}{}",
            "{\"value\":\"not array\"}",
            "{\"value\":[{\"notName\":1}]}",
            "{\"value\":[",
            "{\"value\":" + "[".repeat(65) + "]".repeat(65) + "}",
        )) {
            val t = Transport(reply(text))
            graph(t).use { rejected { it.list("/") } }
            t.assertOnlyRequests(1)
        }
    }

    @Test fun emptyDriveUploadFinishesOnceAndDoesNotSendBearerToSession() {
        val session = "https://www.googleapis.com/upload/drive/v3/files/id?upload_id=test"
        val t = Transport(
            reply("""{"files":[{"id":"id","name":"zero","mimeType":"application/octet-stream"}]}"""),
            Reply(Body(""), location = session),
            reply("{}"),
        )
        drive(t).use { client ->
            val output = client.openWrite("/zero")
            output.close()
            output.close()
        }
        assertEquals(3, t.requests.size)
        assertEquals(2, t.tokenCalls)
        assertEquals("PATCH", t.requests[1].method)
        assertEquals("PUT", t.requests[2].method)
        assertEquals(session, t.requests[2].url.toString())
        assertEquals("bytes */0", t.requests[2].header("Content-Range"))
        assertNull(t.requests[2].header("Authorization"))
        assertEquals(0L, t.requests[2].body!!.contentLength())
        assertTrue(t.provided.all { it.body.closed })
    }

    @Test fun totalTimeBudgetRejectsBeforeAnotherPage() {
        var clock = 0L
        val budget = CloudListingBudget(CloudListingLimits(maxDurationMillis = 100L)) { clock }
        budget.beginPage()
        clock = 100L
        rejected { budget.beginPage() }
    }

    @Test fun serverErrorsNeverEchoBodyOrRetryPagination() {
        val t = Transport(Reply(Body("""{"error":"private cursor https://secret.invalid/xyz"}"""), 429))
        graph(t).use {
            val failure = rejected { it.list("/") }
            assertFalse(failure.message.orEmpty().contains("secret"))
            assertTrue(failure.message.orEmpty().contains("429"))
        }
        t.assertOnlyRequests(1)
    }
}

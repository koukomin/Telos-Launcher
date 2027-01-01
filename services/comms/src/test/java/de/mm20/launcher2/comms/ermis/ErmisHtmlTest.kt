package de.mm20.launcher2.comms.ermis

import javax.mail.Session
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import java.util.Properties
import org.junit.Assert.*
import org.junit.Test

class ErmisHtmlTest {
    // Synthetic URLs only: the tests exercise parsing, never a network request.
    private fun cleartextUrl(authority: String, path: String = ""): String =
        java.net.URI("http", authority, path, null, null).toASCIIString()

    @Test fun preservesPassiveTablesAndLinksButRemovesScriptsFormsAndTracking() {
        val result = ErmisHtml.sanitize("""<table><tr><td colspan="2"><b>Invoice</b></td></tr></table><script>alert(1)</script><img src="https://tracker.example/pixel"><form action="https://steal.example"><input name="secret"></form><a href="javascript:alert(1)" onclick="alert(1)">bad</a><a href="https://example.org">safe</a><style>@import url(https://tracker.example);</style>""")
        assertTrue(result.contains("<table>")); assertTrue(result.contains("<b>Invoice</b>"))
        assertTrue(result.contains("https://example.org"))
        for (forbidden in listOf("<script", "<img", "<form", "<input", "javascript:", "onclick", "<style", "tracker.example", "steal.example")) assertFalse(forbidden, result.contains(forbidden))
    }
    @Test fun alternativeKeepsOnePlainBodyAndSafeHtmlSeparately() {
        val part = MimeMultipart("alternative")
        part.addBodyPart(MimeBodyPart().apply { setText("Plain version", "UTF-8") })
        part.addBodyPart(MimeBodyPart().apply { setContent("<p><b>Rich version</b></p>", "text/html; charset=UTF-8") })
        val original = MimeMessage(Session.getInstance(Properties())).apply { setContent(part); saveChanges() }
        val wire = java.io.ByteArrayOutputStream().also { original.writeTo(it) }.toByteArray()
        val result = ErmisMime.read(MimeMessage(Session.getInstance(Properties()), wire.inputStream()))
        assertEquals("Plain version", result.body)
        assertTrue(result.html.contains("<b>Rich version</b>"))
        assertTrue(result.attachments.isEmpty())
    }
    @Test fun userinfoHrefLosesItsLinkButKeepsText() {
        val result = ErmisHtml.sanitize("<a href=\"https://trusted.example@evil.example/login\">Sign in</a>")
        assertTrue(result.contains("Sign in")); assertFalse(result.contains("evil.example")); assertFalse(result.contains("href"))
    }
    @Test fun mismatchedAnchorDomainGetsRealHostAppended() {
        val result = ErmisHtml.sanitize("<a href=\"https://evil.example/login\">www.trusted.example</a>")
        assertTrue(result, result.contains("(evil.example)"))
        val honest = ErmisHtml.sanitize("<a href=\"https://mail.trusted.example/inbox\">trusted.example</a>")
        assertFalse(honest, honest.contains("(mail.trusted.example)"))
    }
    @Test fun overlongHrefLosesItsLink() {
        val result = ErmisHtml.sanitize("<a href=\"https://example.org/" + "a".repeat(2100) + "\">link</a>")
        assertTrue(result.contains("link")); assertFalse(result.contains("href"))
    }
    @Test fun externalUrlsRejectNonWebSchemesCredentialsAndAmbiguousAuthorities() {
        for (unsafe in listOf(
            "javascript:alert(1)", "file:///data/local", "content://provider/secret",
            "intent://evil.example/#Intent;end", "data:text/html,hi", "ftp://example.org",
            "//example.org", "https:example.org", "https://trusted.example@evil.example/path",
            "https://example.org:65536", "https://example.org\\evil.example/path",
            cleartextUrl("0177.0.0.1"), cleartextUrl("2130706433"), cleartextUrl("0x7f000001"),
        )) assertNull(unsafe, ErmisMailLinks.validatedUrl(unsafe))
        assertEquals("https://example.org/path?a=1#b", ErmisMailLinks.validatedUrl("HTTPS://EXAMPLE.ORG:443/path?a=1#b"))
        assertEquals(cleartextUrl("example.org", "/"), ErmisMailLinks.validatedUrl(cleartextUrl("example.org")))
        assertEquals("https://xn--mxail5a.gr/", ErmisMailLinks.validatedUrl("https://xn--mxail5a.gr"))
    }

    @Test fun nativeLinkListContainsOnlySanitizedHttpAnchorsAndNoRepeatedPhishingLabel() {
        val safe = ErmisMailLinks.safeDocument("""
            <a href="https://evil.example/login">trusted.example</a>
            <a href="https://evil.example/login">Duplicate</a>
            <a href="file:///private">Secret</a>
            <a href="${cleartextUrl("example.org")}">Plain HTTP</a>
            <img src="https://tracker.example/pixel">
        """.trimIndent())
        val rechecked = ErmisMailLinks.safeDocument(safe)
        val links = ErmisMailLinks.links(rechecked)
        assertEquals(listOf("https://evil.example/login", cleartextUrl("example.org", "/")), links.map { it.url })
        assertEquals("trusted.example (evil.example)", links.first().label)
        assertFalse(rechecked.contains("tracker.example"))
    }

    @Test fun webViewCanOnlyReviewUserActivatedMainFrameLinksInTheActualDocument() {
        val link = "https://example.org/"
        val document = setOf(link)
        assertNull(ErmisMailLinks.reviewedGestureUrl(link, false, true, document))
        assertNull(ErmisMailLinks.reviewedGestureUrl(link, true, false, document))
        assertNull(ErmisMailLinks.reviewedGestureUrl("https://other.example/", true, true, document))
        assertNull(ErmisMailLinks.reviewedGestureUrl("file:///data", true, true, document))
        assertEquals(link, ErmisMailLinks.reviewedGestureUrl("https://example.org", true, true, document))
    }

    @Test fun oversizedHtmlFallsBackRatherThanGrowingCache() {
        assertEquals("", ErmisHtml.sanitize("x".repeat(ErmisHtml.MAX_HTML + 1)))
    }
}

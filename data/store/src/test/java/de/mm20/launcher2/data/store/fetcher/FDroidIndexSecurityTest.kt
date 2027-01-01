package de.mm20.launcher2.data.store.fetcher

import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FDroidIndexSecurityTest {
    private val now = 1798779729419L
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val pin = FDroidRepository.FDROID_PIN

    private fun reject(block: () -> Unit) {
        try {
            block()
            fail("Invalid or untrusted F-Droid input was accepted")
        } catch (_: Exception) {
            // Expected fail-closed result.
        }
    }

    private fun fixture(): File = File.createTempFile("fdroid-test-entry-", ".jar").also { file ->
        // Frozen public fixture fetched from https://f-droid.org/repo/entry.jar.
        // Embedded as base64 so the test does not depend on a binary resource file.
        val encoded =
        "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" 
        file.writeBytes(java.util.Base64.getDecoder().decode(encoded))
    }

    @Test fun realSignedEntryAuthenticatesExactIndexBytes() {
        val file = fixture()
        val index = File.createTempFile("fdroid-test-index-", ".json")
        try {
            val entry = FDroidIndexSecurity.verifyEntry(file, pin, now)
            // Frozen public fixture fetched from https://f-droid.org/repo/entry.jar.
            assertEquals(FDroidEntry("1c01f8040c8e35631c157d41b0c7b1895a55baf1408d28577a6a082948d31b87", 82577053L, now), entry)
            val small = FDroidEntry(hash, 3, now)
            index.writeText("abc")
            FDroidIndexSecurity.verifyIndex(index, small)
            index.writeText("abd")
            reject { FDroidIndexSecurity.verifyIndex(index, small) }
            index.writeText("ab")
            reject { FDroidIndexSecurity.verifyIndex(index, small) }
        } finally { file.delete(); index.delete() }
    }

    @Test fun unsignedWrongPinAndTamperedPayloadAreRejected() {
        val signed = fixture()
        val tampered = File.createTempFile("fdroid-tampered-", ".jar")
        val unsigned = File.createTempFile("fdroid-unsigned-", ".jar")
        try {
            reject { FDroidIndexSecurity.verifyEntry(signed, "0".repeat(64), now) }
            JarFile(signed, false).use { jar ->
                JarOutputStream(tampered.outputStream()).use { out ->
                    val entries = jar.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        out.putNextEntry(JarEntry(entry.name))
                        if (entry.name == "entry.json") out.write("""{"timestamp":$now,"index":{"name":"/index-v2.json","size":4,"sha256":"$hash"}}""".toByteArray())
                        else jar.getInputStream(entry).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
            JarOutputStream(unsigned.outputStream()).use { out ->
                out.putNextEntry(JarEntry("entry.json"))
                out.write("""{"timestamp":$now,"index":{"name":"/index-v2.json","size":3,"sha256":"$hash"}}""".toByteArray())
                out.closeEntry()
            }
            reject { FDroidIndexSecurity.verifyEntry(tampered, pin, now) }
            reject { FDroidIndexSecurity.verifyEntry(unsigned, pin, now) }
        } finally { signed.delete(); tampered.delete(); unsigned.delete() }
    }

    @Test fun descriptorRejectsStaleWrongNameAndUnboundedSize() {
        fun descriptor(timestamp: Long = now, name: String = "/index-v2.json", size: Long = 3) =
            JSONObject().put("timestamp", timestamp).put("index", JSONObject()
                .put("name", name).put("sha256", hash).put("size", size))
        assertEquals(FDroidEntry(hash, 3, now), FDroidIndexSecurity.descriptor(descriptor(), now))
        reject { FDroidIndexSecurity.descriptor(descriptor(timestamp = now - 46L * 24 * 60 * 60 * 1000), now) }
        reject { FDroidIndexSecurity.descriptor(descriptor(timestamp = now + 2L * 24 * 60 * 60 * 1000), now) }
        reject { FDroidIndexSecurity.descriptor(descriptor(name = "/index-v1.json"), now) }
        reject { FDroidIndexSecurity.descriptor(descriptor(size = FDroidIndexSecurity.MAX_INDEX_BYTES + 1), now) }
    }

    @Test fun repositoryPinsAreOriginAndPathScopedAndNeverTrustOnFirstUse() {
        assertEquals(FDroidRepository.FDROID_PIN, FDroidRepository.parse("https://f-droid.org/repo/").certificateSha256)
        assertEquals(FDroidRepository.FDROID_PIN, FDroidRepository.parse("https://f-droid.org/archive").certificateSha256)
        assertEquals(FDroidRepository.IZZY_PIN, FDroidRepository.parse("https://apt.izzysoft.de/fdroid/repo").certificateSha256)
        val custom = FDroidRepository.parse("https://example.test:8443/repo?fingerprint=$pin")
        assertEquals("https://example.test:8443/repo/App_10.apk", custom.fileUrl("/App_10.apk"))
        assertEquals(pin, custom.certificateSha256)
        for (url in listOf(
            java.net.URI("http", "f-droid.org", "/repo", null).toASCIIString(),
            "https://f-droid.org.evil.test/repo",
            "https://f-droid.org@evil.test/repo",
            "https://f-droid.org/other",
            "https://f-droid.org/repo?fingerprint=${"0".repeat(64)}",
            "https://example.test/repo",
            "https://example.test/repo?fingerprint=unknown",
            "https://example.test/repo/../foo?fingerprint=$pin",
            "https://example.test/repo%2fother?fingerprint=$pin",
            "https://example.test/repo?fingerprint=$pin&another=1",
        )) reject { FDroidRepository.parse(url) }
        for (name in listOf("../app.apk", "/../app.apk", "//evil.test/a.apk", "https://evil.test/a.apk", "app%2fthing.apk", "app.apk?x=1")) {
            reject { custom.fileUrl(name) }
        }
    }

    @Test fun onlyMatchingStableCompatibleSignedMetadataIsChosen() {
        val repo = FDroidRepository.parse("https://f-droid.org/repo")
        val signer = "a".repeat(64)
        val base = FDroidApk(hash, "/app_10.apk", hash, 10, 10, "1.0", now,
            listOf("arm64-v8a"), 23, null, listOf(signer), emptyList())
        val bad = listOf(
            base.copy(versionCode = 20, abis = listOf("x86")),
            base.copy(versionCode = 21, minSdk = 35),
            base.copy(versionCode = 22, maxSdk = 28),
            base.copy(versionCode = 23, key = "0".repeat(64)),
            base.copy(versionCode = 24, sha256 = ""),
            base.copy(versionCode = 25, name = "/../evil.apk"),
            base.copy(versionCode = 26, signers = listOf("b".repeat(64))),
            base.copy(versionCode = 27, releaseChannels = listOf("beta")),
        )
        val pick = FDroidApkSelection.choose(bad + base, repo, signer, null, listOf("arm64-v8a"), 34)
        assertEquals(base, pick)
        assertNull(FDroidApkSelection.choose(bad, repo, signer, null, listOf("arm64-v8a"), 34))
        val next = base.copy(versionCode = 11)
        assertEquals(base, FDroidApkSelection.choose(listOf(base, next), repo, signer, 10, listOf("arm64-v8a"), 34))
        assertEquals(next, FDroidApkSelection.choose(listOf(base, next), repo, signer, null, listOf("arm64-v8a"), 34))
    }
}

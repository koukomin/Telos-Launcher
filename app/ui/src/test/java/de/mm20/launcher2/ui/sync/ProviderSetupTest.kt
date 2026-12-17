package de.mm20.launcher2.ui.sync

import org.junit.Assert.*
import org.junit.Test

class ProviderSetupTest {
    @Test fun guidedInternxtFieldsProduceEncryptedConfig() {
        val fields = providerFields("internxt")
        val options = providerOptions(fields, mapOf("email" to "user@example.invalid", "pass" to "secret"), "")
        val setup = Setup().addRemote("private", "internxt", options, null) { "obscured" }
        assertFalse(setup.config.contains("secret"))
        assertTrue(setup.plain().contains("pass = obscured"))
        assertFalse(setup.plain().contains("secret"))
    }

    @Test fun guidedFieldsRejectInjectionAndDuplicateOverrides() {
        val fields = providerFields("sftp")
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, mapOf("host" to "server\ncommand=unsafe"), "") }
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, mapOf("host" to "server", "port" to "99999"), "") }
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, mapOf("host" to "server"), "host=other") }
        val webdav = providerFields("webdav")
        assertThrows(IllegalArgumentException::class.java) { providerOptions(webdav, mapOf("url" to "http://insecure"), "") }
        assertEquals("url=https://example.invalid", providerOptions(webdav, mapOf("url" to "https://example.invalid"), ""))
    }

    @Test fun cryptAndS3ExposeRequiredConnectionFields() {
        val crypt = providerFields("crypt")
        assertEquals("remote=base:vault\npassword=secret", providerOptions(crypt, mapOf("remote" to "base:vault", "password" to "secret"), ""))
        assertThrows(IllegalArgumentException::class.java) { providerOptions(crypt, mapOf("remote" to "base:vault"), "") }
        val s3 = providerFields("s3")
        assertThrows(IllegalArgumentException::class.java) { providerOptions(s3, emptyMap(), "") }
        assertEquals("provider=AWS", providerOptions(s3, mapOf("provider" to "AWS"), ""))
    }

    @Test fun s3PresetsRequireSecureEndpointsWhereNeeded() {
        val fields = providerFields("s3")
        assertEquals(setOf("Cloudflare", "Wasabi", "Minio", "Storj"), s3Presets.values.toSet())
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, mapOf("provider" to "Cloudflare"), "") }
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, mapOf("provider" to "Minio", "endpoint" to "http://nas.invalid"), "") }
        val options = providerOptions(fields, mapOf("provider" to "Cloudflare", "endpoint" to "https://example.invalid", "region" to "auto"), "")
        assertTrue(options.contains("endpoint=https://example.invalid"))
        assertTrue(options.contains("region=auto"))
    }
}

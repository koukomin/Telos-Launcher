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

    @Test fun ftpsRequiresEncryptedTransportAndCredentials() {
        val fields = providerFields("ftp")
        val values = mapOf("host" to "server.invalid", "user" to "user", "pass" to "password")
        val options = providerOptions(fields, values, "", "ftp")
        assertTrue(options.contains("explicit_tls=true"))
        assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, values - "pass", "", "ftp") }
        for (option in listOf("explicit_tls=false", "tls=false", "no_check_certificate=true", "allow_insecure_tls_ciphers=true")) {
            assertThrows(IllegalArgumentException::class.java) { providerOptions(fields, values, option, "ftp") }
        }
    }

    @Test fun additionalCloudAndNasFieldsAreAvailable() {
        assertTrue(setOf("box", "gcs").all { it in oauthProviders })
        assertTrue(providerFields("azureblob").map { it.key }.containsAll(listOf("account", "key")))
        assertTrue(providerFields("sftp").any { it.key == "host_keys" })
        assertTrue(providerFields("smb").any { it.key == "domain" })
        val azure = providerOptions(providerFields("azureblob"), mapOf("account" to "example", "key" to "secret"), "", "azureblob")
        val setup = Setup().addRemote("azure", "azureblob", azure, null) { it }
        assertFalse(setup.config.contains("secret"))
    }
}

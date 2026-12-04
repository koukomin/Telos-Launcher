package de.mm20.launcher2.backup

import de.mm20.launcher2.security.SecretString
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TelosSnapshotArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun encryptedRoundTripAcrossMultipleRecords() {
        val content = ByteArray(150_003).also { Random(23).nextBytes(it) }
        val source = folder.newFolder("source")
        File(source, "launcher").writeBytes(content)
        File(source, "notes").mkdir()
        File(source, "notes/first.txt").writeText("Telos")
        val backup = File(folder.root, "one.telosbak")
        val other = File(folder.root, "two.telosbak")
        val output = folder.newFolder("output")
        passphrase().use { password ->
            TelosSnapshotArchive.write(source, backup, password)
            TelosSnapshotArchive.write(source, other, password)
            assertFalse(backup.readBytes().contentEquals(other.readBytes()))
            backup.inputStream().use { TelosSnapshotArchive.read(it, output, password) }
        }
        assertArrayEquals(content, File(output, "launcher").readBytes())
        assertEquals("Telos", File(output, "notes/first.txt").readText())
        assertFalse(File(output, ".telos-manifest.json").exists())
    }

    @Test
    fun wrongPassphraseNeverPublishesRestoreContents() {
        val backup = encryptedSnapshot()
        val output = folder.newFolder("output")
        SecretString("wrong-password".toCharArray()).use { wrong ->
            assertThrows(AEADBadTagException::class.java) {
                backup.inputStream().use { TelosSnapshotArchive.read(it, output, wrong) }
            }
        }
        assertTrue(output.list().orEmpty().isEmpty())
    }

    @Test
    fun tamperedFooterRejectsTheEntireArchive() {
        val backup = encryptedSnapshot()
        val original = backup.readBytes()
        val broken = original.clone().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        val output = File(folder.root, "output")
        passphrase().use { password ->
            assertThrows(AEADBadTagException::class.java) {
                TelosSnapshotArchive.read(broken.inputStream(), output, password)
            }
        }
        assertFalse(output.exists())
    }

    @Test
    fun plaintextRoundTripAndChecksumMismatch() {
        val source = folder.newFolder("source")
        File(source, "launcher").writeText("original")
        val backup = File(folder.root, "plain.telosbak")
        TelosSnapshotArchive.write(source, backup, null)
        val output = File(folder.root, "valid")
        backup.inputStream().use { TelosSnapshotArchive.read(it, output, null) }
        assertEquals("original", File(output, "launcher").readText())

        // Recreate ZIP CRCs and the plaintext envelope while preserving the original SHA-256 manifest.
        val tampered = ByteArrayOutputStream()
        val reader = DataInputStream(backup.inputStream())
        reader.use {
            val magic = ByteArray(TelosSnapshotArchive.magicSize).also(it::readFully)
            val header = ByteArray(it.readInt()).also(it::readFully).toString(Charsets.UTF_8)
            val zipBytes = ByteArrayOutputStream()
            ZipOutputStream(zipBytes).use { zip ->
                ZipInputStream(it).use { previous ->
                    while (true) {
                        val entry = previous.nextEntry ?: break
                        zip.putNextEntry(ZipEntry(entry.name))
                        if (entry.name == "launcher") zip.write("modified".toByteArray())
                        else previous.copyTo(zip)
                        zip.closeEntry()
                    }
                }
            }
            val updatedHeader = buildJsonObject {
                for ((key, value) in Json.parseToJsonElement(header).jsonObject) put(key, value)
                put("payloadSize", zipBytes.size())
            }.toString().toByteArray(Charsets.UTF_8)
            DataOutputStream(tampered).use { bytes ->
                bytes.write(magic)
                bytes.writeInt(updatedHeader.size)
                bytes.write(updatedHeader)
                zipBytes.writeTo(bytes)
            }
        }

        val staged = File(folder.root, "invalid")
        val error = assertThrows(IOException::class.java) {
            TelosSnapshotArchive.read(tampered.toByteArray().inputStream(), staged, null)
        }
        assertEquals("Snapshot entry checksum does not match", error.message)
        assertFalse(staged.exists())
    }

    private fun encryptedSnapshot(): File {
        val source = folder.newFolder("source")
        File(source, "launcher").writeText("sensitive settings")
        return File(folder.root, "snapshot.telosbak").also { backup ->
            passphrase().use { TelosSnapshotArchive.write(source, backup, it) }
        }
    }

    private fun passphrase() = SecretString("snapshot-test-passphrase".toCharArray())
}

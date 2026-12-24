package de.mm20.launcher2.ui.sync

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncTest {
    @get:Rule val temp = TemporaryFolder()
    private val job = SyncJob(name = "Photos", local = "/sdcard/Photos", remote = "drive:Photos")

    @Test fun syncthingFolderTypesAndIds() {
        assertEquals("sendreceive", SyncthingFolders.typeFlag(true, true))
        assertEquals("receiveonly", SyncthingFolders.typeFlag(false, true))
        assertEquals("sendonly", SyncthingFolders.typeFlag(true, false))
        assertEquals("photos", SyncthingFolders.folderId("Photos"))
        assertTrue(SyncthingFolders.folderId("Φωτογραφίες").isNotBlank())
    }

    @Test fun tierPriorityAndReboot() {
        assertEquals(Tier.ROOT, selectTier({ true }, { error("unreachable") }))
        var connected = true
        val binder = { check(connected); true }
        assertEquals(Tier.SHIZUKU, selectTier({ false }, binder))
        connected = false
        assertEquals(Tier.STANDARD, selectTier({ false }, binder))
        assertEquals(Tier.STANDARD, selectTier({ error("no su") }, { false }))
    }

    @Test fun verifiedUpdateOrNoChange() {
        val archive = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { out ->
                out.putNextEntry(ZipEntry("rclone-v2.0.0-linux-arm64/rclone"))
                out.write("new".toByteArray())
            }
        }.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(archive).hex()
        val responses = mapOf("version.txt" to "rclone v2.0.0".toByteArray(),
            "v2.0.0/SHA256SUMS" to "$digest  rclone-v2.0.0-linux-arm64.zip".toByteArray(),
            "v2.0.0/rclone-v2.0.0-linux-arm64.zip" to archive)
        val requests = mutableListOf<String>()
        val updater = Release(temp.root) { requests.add(it); responses.getValue(it).inputStream() }
        var installed = "old"
        val install = { f: File, _: String -> installed = f.readText() }
        updater.update("v2.0.0", "arm64", install)
        assertEquals(listOf("version.txt"), requests)
        assertEquals("v2.0.0", updater.update("v1.9.0", "arm64", install))
        assertEquals("new", installed)
        archive[0] = 0
        installed = "working"
        assertThrows(SecurityException::class.java) { updater.update("v1.0.0", "arm64", install) }
        assertEquals("working", installed)
        assertTrue(temp.root.list()!!.isEmpty())
    }

    @Test fun progressAndPreview() {
        val parser = SyncLog(setOf("old"))
        assertNull(parser.parse("not json"))
        assertNull(parser.parse("{\"stats\":"))
        val p = parser.parse("""{"stats":{"bytes":21,"totalBytes":42,"speed":3.5,"eta":6,"transfers":2,"errors":1,"transferring":[{"name":"one","percentage":50}]}}""")!!
        assertEquals(Progress(21, 42, 3.5, 6, 2, 1, listOf(ActiveFile("one", 50))), p)
        listOf("old", "new", "new").forEach { parser.parse("""{"skipped":"copy","object":"$it"}""") }
        parser.parse("""{"skipped":"delete","object":"gone"}""")
        assertEquals(Preview(1, 1, 1), parser.preview)
        val report = parser.report("job")
        assertEquals(listOf(PreviewEntry("new", PreviewAction.ADD), PreviewEntry("old", PreviewAction.MODIFY),
            PreviewEntry("gone", PreviewAction.DELETE)), report.entries)
        assertFalse(report.truncated)
        assertEquals("job", report.jobId)
    }

    @Test fun deleteLimitFailureIsReportedWithoutLeakingProviderOutput() {
        val log = SyncLog()
        log.parse("""{"level":"error","msg":"Couldn't move into backup dir: --max-delete threshold reached","object":"private-file"}""")
        val failure = assertThrows(SyncProblem::class.java) { log.check(Output(7, "private provider output")) }
        assertEquals(SyncFailure.DELETE_LIMIT, failure.reason)
        assertNull(failure.message)
        log.check(Output(0, ""))
        val bisync = SyncLog()
        bisync.parse("""{"level":"error","msg":"too many deletes (>50%, 2 of 3) on Path1"}""")
        assertEquals(SyncFailure.DELETE_LIMIT, assertThrows(SyncProblem::class.java) { bisync.check(Output(1, "")) }.reason)
        assertEquals(SyncFailure.GENERIC, assertThrows(SyncProblem::class.java) { SyncLog().check(Output(7, "private")) }.reason)
    }

    @Test fun activityIsBoundedAndRetainsSafeStatus() {
        var setup = Setup(jobs = listOf(job))
        repeat(105) { setup = setup.recordStatus(job, if (it == 104) "⚠:NETWORK" else "✓", false, false, it.toLong()) }
        assertEquals(100, setup.activity.size)
        assertEquals(5L, setup.activity.first().time)
        assertEquals("⚠:NETWORK", setup.activity.last().status)
        assertEquals("⚠:NETWORK", setup.jobs.single().status)
        val restored = kotlinx.serialization.json.Json.decodeFromString(Setup.serializer(), kotlinx.serialization.json.Json.encodeToString(Setup.serializer(), setup))
        assertEquals(setup, restored)
        assertTrue(kotlinx.serialization.json.Json.decodeFromString(Setup.serializer(), "{}").activity.isEmpty())
    }

    @Test fun connectionCheckListsWithoutMutatingTheRemote() {
        var command: List<String>? = null
        val cli = Cli { args, _ -> command = args; Output(0, "[]") }
        cli.checkConnection("example:")
        assertEquals(listOf("lsjson", "example:"), command!!.take(2))
        assertTrue(command!!.containsAll(listOf("--max-depth=1", "--dirs-only", "--contimeout=10s", "--timeout=30s")))
        assertThrows(SyncProblem::class.java) { Cli { _, _ -> Output(4, "") }.checkConnection("example:") }
    }

    @Test fun textSampleIsBoundedAndRejectsBinaryData() {
        var args: List<String>? = null
        val cli = Cli { command, _ -> args = command; Output(0, "a".repeat(70000)) }
        assertEquals(8192, cli.textSample("fixture:file")!!.length)
        assertTrue(args!!.containsAll(listOf("--head=8192", "--retries=1", "--low-level-retries=1")))
        assertNull(Cli { _, _ -> Output(0, "binary\u0000data") }.textSample("fixture:file"))
        assertNull(Cli { _, _ -> Output(0, "invalid\uFFFDdata") }.textSample("fixture:file"))
        assertEquals("abc", readBoundedUtf8("abc".byteInputStream(), 3))
        assertThrows(SyncProblem::class.java) { readBoundedUtf8("abcd".byteInputStream(), 3) }
        val split = ByteArray(8192) { 'a'.code.toByte() }.apply { this[lastIndex] = 0xCE.toByte() }
        assertEquals(8191, readBoundedUtf8(split.inputStream(), 8192).length)
        assertTrue(readBoundedUtf8(byteArrayOf(0xCE.toByte()).inputStream(), 8192).contains('\uFFFD'))
    }

    @Test fun capabilitiesPreserveUnknownFeatures() {
        val cli = Cli { args, _ ->
            assertEquals(listOf("backend", "features", "example:"), args.take(3))
            Output(0, """{"Features":{"Move":true,"Copy":false},"Hashes":["md5"]}""")
        }
        assertEquals(BackendCapabilities(true, false, listOf("md5")), cli.capabilities("example:"))
        assertEquals(BackendCapabilities(null, null, null), Cli { _, _ -> Output(0, "{}") }.capabilities("example:"))
    }

    @Test fun previewBoundsDisplayedEntriesWithoutLosingCounts() {
        val parser = SyncLog()
        repeat(510) { parser.parse("""{"skipped":"copy","object":"file$it"}""") }
        assertEquals(510, parser.report("job").summary.added)
        assertEquals(500, parser.report("job").entries.size)
        assertTrue(parser.report("job").truncated)
    }

    @Test fun commands() {
        fun SyncJob.args(preview: Boolean = false) = command("stamp", preview, 30, "/work")
        assertFalse(job.versioningEnabled)
        assertEquals("copy", job.args().first())
        assertTrue("--backup-dir=drive:.telos_kados/${job.id}/stamp" in job.args())
        val down = job.copy(direction = Direction.DOWNLOAD, mirror = true).args()
        assertEquals(listOf("sync", job.remote, job.local), down.take(3))
        assertTrue("--max-delete=15" in down)
        val both = job.copy(direction = Direction.BOTH, provider = "internxt", versioningEnabled = true)
        assertTrue(both.args().containsAll(listOf("bisync", "--resync", "--compare=size", "--max-delete=50", "--suffix-keep-extension",
            "--backup-dir1=/sdcard/.telos_versions/${job.id}/stamp", "--backup-dir2=drive:.telos_versions/${job.id}/stamp")))
        assertFalse("--resync" in both.copy(initialized = true).args())
        assertTrue("--dry-run" in both.args(true))
        listOf("--rc", "--config=other", "--force", "--max-delete=-1", "--password-command=foo").forEach {
            assertThrows(IllegalArgumentException::class.java) { job.copy(flags = it).args() }
        }
        assertThrows(IllegalArgumentException::class.java) { relative("../gone") }
    }

    @Test fun cloudEndpointsKeepArchivesSeparateAndRequireNetwork() {
        val cloud = job.copy(local = "first:photos", remote = "second:backup", sourceProvider = "internxt", direction = Direction.BOTH)
        cloud.validate()
        assertTrue(cloud.requiresNetwork)
        assertTrue(cloud.command("stamp", false, 0, "/work").containsAll(listOf(
            "--compare=size", "--backup-dir1=first:.telos_kados/${job.id}/source/stamp",
            "--backup-dir2=second:.telos_kados/${job.id}/destination/stamp")))
        assertFalse(job.copy(remote = "/sdcard/Backup").requiresNetwork)
        assertTrue(cloud.copy(remote = "/sdcard/Backup").requiresNetwork)
        assertThrows(IllegalArgumentException::class.java) { cloud.copy(remote = "first:photos/subfolder").validate() }
        assertThrows(IllegalArgumentException::class.java) { cloud.copy(remote = "FIRST:/PHOTOS").validate() }
        assertThrows(IllegalArgumentException::class.java) { cloud.copy(local = "first:../unsafe").validate() }
        job.copy(local = "/sdcard/a", remote = "/sdcard/A").validate()
    }

    @Test fun retentionAndVersionLimits() {
        val day = 86400000L
        val global = Retention(2, PeriodUnit.WEEKS)
        assertEquals(15 * day, job.batch(job.remote, 0, null, 15).expiresAt)
        assertEquals(14 * day, job.batch(job.remote, 0, global, 15).expiresAt)
        assertNull(job.copy(retention = Retention(unit = PeriodUnit.NEVER)).batch(job.remote, 0, global, 15).expiresAt)
        assertEquals(31 * day, Retention(1, PeriodUnit.MONTHS).expires(0))
        val batch = job.copy(retention = Retention(90)).batch(job.remote, 0, global, 15)
        val item = HistoryItem(job.id, job.name, "file", "bin", 800000, 0, batch.expiresAt, true, false, false)
        assertTrue(job.prune(listOf(item), 90 * day).isEmpty())
        assertEquals(setOf(item), job.prune(listOf(item), 90 * day + 1))
        assertEquals(setOf(item), job.copy(quotaMb = 1).prune(listOf(item, item.copy(deletedAt = 1)), day))
        val versions = (1..5).map { item.copy(version = true, deletedAt = it * day) }
        assertEquals(versions.take(2).toSet(), job.copy(maxVersions = 3).prune(versions, 6 * day))
        assertEquals(versions.take(3).toSet(), job.copy(maxAgeDays = 2).prune(versions, 6 * day))
    }

    @Test fun authenticatedExport() {
        val password = "example password"
        val data = "private setup".toByteArray()
        val bytes = SetupBundle.export(data, password)
        assertFalse(bytes.decodeToString().contains("private setup"))
        assertArrayEquals(data, SetupBundle.restore(bytes, password))
        bytes[33] = (bytes[33].toInt() xor 1).toByte()
        assertThrows(javax.crypto.AEADBadTagException::class.java) { SetupBundle.restore(bytes, password) }
    }

    @Test fun nativeCliRoundTrip() {
        val binary = System.getenv("TELOS_TEST_RCLONE") ?: ""
        assumeTrue(File(binary).canExecute())
        val password = randomBytes(32).base64()
        val config = temp.newFile("rclone.conf")
        config.writeText(NativeConfig.encrypt("[fixture]\ntype = local\n[second]\ntype = local\n", password))
        assertFalse(config.readText().contains("fixture"))
        val cli = Cli { args, log ->
            val pb = ProcessBuilder(listOf(binary, "--config=$config", "--ask-password=false") + args)
            assertFalse(pb.command().any { password in it })
            pb.directory(temp.root)
            pb.environment().putAll(configEnv(password))
            val child = pb.start()
            val output = child.inputStream.bufferedReader().readText()
            child.errorStream.bufferedReader().forEachLine(log)
            Output(child.waitFor(), output)
        }
        assertEquals(setOf("fixture:", "second:"), cli.call("listremotes").checked().lines().filter { it.isNotBlank() }.toSet())
        val left = temp.newFolder("conflict-left")
        val right = temp.newFolder("conflict-right")
        File(left, "notes.txt").writeText("base")
        File(left, "stable.txt").writeText("unchanged")
        val conflict = job.copy(local = left.path, remote = right.path, direction = Direction.BOTH, provider = "internxt")
        cli.run(conflict.command("first", false, 2, temp.root.path)) {}.checked()
        File(left, "notes.txt").writeText("local change")
        File(right, "notes.txt").writeText("different remote change")
        val conflictLog = SyncLog(setOf("notes.txt", "stable.txt"))
        cli.run(conflict.copy(initialized = true).command("preview", true, 2, temp.root.path)) { conflictLog.parse(it) }.checked()
        assertTrue(conflictLog.report(conflict.id).hasRenames)
        assertTrue(conflictLog.report(conflict.id).entries.contains(PreviewEntry("notes.txt", PreviewAction.RENAME)))
        assertEquals("local change", File(left, "notes.txt").readText())
        assertEquals("different remote change", File(right, "notes.txt").readText())
        val from = temp.newFolder("from")
        val to = temp.newFolder("to")
        File(to, "Albums").mkdir()
        File(to, ".telos_kados").mkdir()
        assertEquals(listOf("Albums"), cli.directories(to.path))
        File(to, "Albums").delete()
        File(to, ".telos_kados").delete()
        val sync = job.copy(local = from.path, remote = to.path, versioningEnabled = true, mirror = true)
        sync.protectFolders()
        listOf(".telos_versions", ".telos_kados").forEach { assertTrue(File(temp.root, "$it/.nomedia").isFile) }
        File(from, "notes.md").writeText("latest")
        File(from, "new").writeText("new")
        val notes = File(to, "notes.md").apply { writeText("old") }
        val gone = File(to, "gone").apply { writeText("lost") }
        val batch = sync.batch(to.path, 1000, null, 30)
        val log = SyncLog(cli.files(to.path).keys)
        cli.run(sync.command(batch.stamp, true, 2, temp.root.path)) { log.parse(it) }.checked()
        assertEquals(Preview(1, 1, 1), log.preview)
        assertEquals("old", notes.readText())
        assertTrue(gone.exists())
        cli.run(sync.command(batch.stamp, false, 2, temp.root.path)) {}.checked()
        val items = mutableListOf<HistoryItem>()
        val history = History(cli) { items.add(it) }
        history.index(batch)
        val version = items.single { it.version }
        val deletion = items.single { !it.version }
        assertTrue(deletion.stored.contains(".telos_kados"))
        assertTrue(version.stored.endsWith("notes.${batch.stamp}.md"))
        history.restore(batch.copy(time = 2000), version, false)
        assertEquals("old", notes.readText())
        assertEquals("latest", File(items.last().stored).readText())
        history.restore(batch, deletion, false)
        assertEquals("lost", gone.readText())
        history.move(batch.copy(time = 3000), "gone")
        assertFalse(gone.exists())
        gone.writeText("current")
        val copy = history.restore(batch.copy(time = 4000), items.last(), true)
        assertEquals("lost", File(copy).readText())
        assertEquals("current", gone.readText())

        val cloud = temp.newFolder("cloud")
        cli.checkConnection("fixture:${cloud.path}")
        assertTrue(cloud.list()!!.isEmpty())
        val features = cli.capabilities("fixture:${cloud.path}")
        assertNotNull(features.hashes)
        val sampleFile = File(cloud, "sample.txt").apply { writeText("a".repeat(70000)) }
        assertEquals(8192, cli.textSample(sampleFile.path)!!.length)
        sampleFile.delete()
        val remote = "fixture:${cloud.path}"
        val twoWay = sync.copy(remote = remote, provider = "internxt", direction = Direction.BOTH)
        File(cloud, "cloud-only").writeText("first")
        cli.run(twoWay.command("initial", false, 0, temp.root.path)) {}.checked()
        assertEquals("first", File(from, "cloud-only").readText())
        assertEquals("latest", File(cloud, "notes.md").readText())
        File(from, "notes.md").writeText("much longer contents")
        val next = twoWay.copy(initialized = true)
        val cloudBatch = next.batch(remote, 5000, null, 30)
        cli.run(next.command(cloudBatch.stamp, false, 0, temp.root.path)) {}.checked()
        history.index(cloudBatch)
        assertEquals("much longer contents", File(cloud, "notes.md").readText())
        assertTrue(items.last().cloud && items.last().version)
        assertTrue(items.last().stored.startsWith("fixture:.telos_versions/"))

        val remoteSource = temp.newFolder("remote-source")
        val remoteDestination = temp.newFolder("remote-destination")
        File(remoteSource, "report.txt").writeText("new contents")
        val report = File(remoteDestination, "report.txt").apply { writeText("old contents") }
        val cloudJob = job.copy(local = "fixture:${remoteSource.path}", remote = "second:${remoteDestination.path}", mirror = true)
        val destinationBatch = cloudJob.batch(cloudJob.remote, 6000, null, 30)
        cli.run(cloudJob.command(destinationBatch.stamp, false, 1, temp.root.path)) {}.checked()
        assertEquals("new contents", report.readText())
        val archived = mutableListOf<HistoryItem>()
        val cloudHistory = History(cli) { archived.add(it) }
        cloudHistory.index(destinationBatch)
        assertTrue(archived.single().stored.startsWith("second:.telos_kados/${job.id}/destination/"))
        cloudHistory.restore(destinationBatch.copy(time = 7000), archived.single(), false)
        assertEquals("old contents", report.readText())
    }
    @Test fun wrappedRemoteAndSetupRoundTrip() {
        val setup = Setup(global = Retention(14)).addRemote("safe", "internxt", "email=test@example.invalid\npass=example", "long example", { "obscured" })
            .save(job.copy(retention = Retention(90), versioningEnabled = true, remote = "safe:Photos"))
        assertEquals("internxt", setup.providerFor("safe:Photos"))
        assertTrue(setup.plain().contains("type = crypt\nremote = safe_base:TelosVault"))
        assertFalse(setup.config.contains("internxt"))
        assertFalse(setup.plain().contains("long example"))
        val encoded = kotlinx.serialization.json.Json.encodeToString(Setup.serializer(), setup)
        val data = SetupBundle.export(encoded.toByteArray(), "test bundle password")
        val restored = SetupBundle.restore(data, "test bundle password").decodeToString()
        assertEquals(setup, kotlinx.serialization.json.Json.decodeFromString(Setup.serializer(), restored))
        assertThrows(IllegalArgumentException::class.java) { setup.configured("[unsafe]\ncommand = example") }
    }

    @Test fun transferLocksReleasedEvenOnFailure() {
        for (failure in listOf("none", "wifi", "transfer")) {
            var wake = false
            var wifi = false
            val result = runCatching {
                withTransferLocks({ wake = true }, { wake = false }, { check(failure != "wifi"); wifi = true }, { wifi = false }) {
                    assertTrue(wake && wifi)
                    check(failure != "transfer")
                }
            }
            assertEquals(failure == "none", result.isSuccess)
            assertFalse(wake || wifi)
        }
    }

    @Test fun nestedFolderUsesMostSpecificPolicy() {
        val child = SyncJob(name = "Private", local = job.local + "/private", remote = "safe:photos")
        val setup = Setup(jobs = listOf(job, child))
        assertEquals(child, setup.ownerOf("${child.local}/notes")?.first)
        assertNull(setup.ownerOf("${job.local}2/notes"))
        assertNull(setup.ownerOf("/sdcard/other"))
    }

    @Test fun disconnectedBinderDowngradesBeforeDispatch() {
        assertEquals(Tier.STANDARD, Tier.SHIZUKU.beforeDispatch { throw IllegalStateException("binder disconnected") })
        assertEquals(Tier.STANDARD, Tier.SHIZUKU.beforeDispatch { false })
        assertEquals(Tier.SHIZUKU, Tier.SHIZUKU.beforeDispatch { true })
        assertEquals(Tier.ROOT, Tier.ROOT.beforeDispatch { false })
    }

    @Test fun journalPrecedesMoveAndFailedBackupStopsRollback() {
        val batch = job.batch(job.local, 1234, null, 30)
        val item = HistoryItem(job.id, job.name, "${job.local}/file", "archive/file", 20, 0, null, false, false, true)
        var journal: HistoryItem? = null
        val commands = mutableListOf<String>()
        val cli = Cli { args, _ ->
            commands.add(args.first())
            when (args.first()) {
                "lsjson" -> if (args[1] == item.original || args[1] == item.stored) Output(0, """{"Size":20,"IsDir":false}""") else Output(3, "")
                "moveto" -> {
                    assertEquals(args[2], journal?.stored)
                    Output(1, "")
                }
                else -> error("Unexpected operation")
            }
        }
        val history = History(cli, { journal = it }) { fail("Failed archive must not be marked complete") }
        assertThrows(IllegalStateException::class.java) { history.restore(batch, item, false) }
        assertTrue(journal!!.version)
        assertFalse("copyto" in commands)
    }
}

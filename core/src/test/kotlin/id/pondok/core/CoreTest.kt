package id.pondok.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object JvmFs : FsOps {
    override fun readLink(file: File): String? =
        if (Files.isSymbolicLink(file.toPath())) Files.readSymbolicLink(file.toPath()).toString() else null
    override fun symlink(target: String, link: File) { Files.createSymbolicLink(link.toPath(), File(target).toPath()) }
    override fun chmod(file: File, mode: Int) { file.setExecutable(mode and 0x40 != 0) }
}

private fun zip(vararg entries: Pair<String, String>): ByteArrayInputStream {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z -> entries.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()) } }
    return ByteArrayInputStream(out.toByteArray())
}

private fun tar(name: String, type: Char, link: String = "", data: String = ""): ByteArray {
    val h = ByteArray(512)
    fun put(off: Int, s: String) = s.toByteArray().copyInto(h, off)
    put(0, name); put(100, "0000755"); put(124, "%011o".format(data.length)); h[156] = type.code.toByte(); put(157, link)
    return h + data.toByteArray().copyOf((data.length + 511) / 512 * 512)
}

class ZipTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun extractsNormalEntries() {
        val dest = tmp.newFolder()
        SafeZip.extract(zip("bot/index.js" to "ok"), dest, JvmFs)
        assertEquals("ok", File(dest, "bot/index.js").readText())
    }

    @Test fun rejectsTraversalAndAbsolute() {
        for (bad in listOf("../evil", "a/../../evil", "/etc/passwd", "a\\..\\evil")) {
            val dest = tmp.newFolder()
            assertThrows(UnsafePathException::class.java) { SafeZip.extract(zip(bad to "x"), dest, JvmFs) }
            assertFalse(File(dest.parentFile, "evil").exists())
        }
    }

    @Test fun rejectsTooManyEntriesAndBombs() {
        assertThrows(IOException::class.java) { SafeZip.extract(zip("a" to "", "b" to ""), tmp.newFolder(), JvmFs, ExtractLimits(maxEntries = 1)) }
        assertThrows(IOException::class.java) { SafeZip.extract(zip("a" to "12345"), tmp.newFolder(), JvmFs, ExtractLimits(maxBytes = 4)) }
    }

    @Test fun doesNotWriteThroughEscapingSymlink() {
        val dest = tmp.newFolder()
        Files.createSymbolicLink(File(dest, "out").toPath(), File("../..").toPath())
        assertThrows(UnsafePathException::class.java) { SafeZip.extract(zip("out/evil" to "x"), dest, JvmFs) }
    }
}

class PathAndTarTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun normalisesInsideRoot() {
        val root = tmp.newFolder()
        val box = PathSandbox(root, JvmFs)
        assertEquals(File(root, "a/c"), box.resolve("/a/./b/../c"))
        assertEquals(root, box.resolve("/"))
        assertThrows(UnsafePathException::class.java) { box.resolve("/a/../..") }
    }

    @Test fun absoluteSymlinkStaysInGuest() {
        val root = tmp.newFolder()
        Files.createSymbolicLink(File(root, "link").toPath(), File("/etc").toPath())
        assertEquals(File(root, "etc/passwd"), PathSandbox(root, JvmFs).resolve("link/passwd"))
    }

    @Test fun tarExtractsFilesAndLinks() {
        val dest = tmp.newFolder()
        val bytes = tar("usr/bin/x", '0', data = "hi") + tar("bin", '2', "usr/bin") + tar("bin/y", '0', data = "yo") + ByteArray(1024)
        SafeTar.extract(ByteArrayInputStream(bytes), dest, JvmFs)
        assertEquals("hi", File(dest, "usr/bin/x").readText())
        assertEquals("yo", File(dest, "usr/bin/y").readText())
    }

    @Test fun tarRejectsTraversal() {
        for (entry in listOf(tar("../evil", '0', data = "x"), tar("a/l", '2', "../../etc"), tar("h", '1', "../secret"))) {
            assertThrows(UnsafePathException::class.java) { SafeTar.extract(ByteArrayInputStream(entry), tmp.newFolder(), JvmFs) }
        }
    }
}

class DownloadTest {
    @get:Rule val tmp = TemporaryFolder()
    private val data = ByteArray(200_000) { (it % 251).toByte() }
    private fun hash() = tmp.newFile().let { it.writeBytes(data); Checksum.sha256(it) }

    @Test fun resumesAfterDrop() {
        val offsets = ArrayList<Long>()
        val source = RangeSource { from ->
            offsets.add(from)
            val end = if (offsets.size == 1) 70_000 else data.size
            RangeResponse(from, data.size.toLong(), ByteArrayInputStream(data.copyOfRange(from.toInt(), end)))
        }
        val target = File(tmp.root, "rootfs")
        ResumableDownloader().download(source, target, hash())
        assertEquals(listOf(0L, 70_000L), offsets)
        assertArrayEquals(data, target.readBytes())
    }

    @Test fun restartsWhenServerIgnoresRange() {
        val target = File(tmp.root, "f")
        File(tmp.root, "f.part").writeBytes(byteArrayOf(9, 9, 9))
        ResumableDownloader().download({ RangeResponse(0, data.size.toLong(), ByteArrayInputStream(data)) }, target, hash())
        assertArrayEquals(data, target.readBytes())
    }

    @Test fun checksumMismatchIsRejected() {
        val target = File(tmp.root, "g")
        assertThrows(IOException::class.java) {
            ResumableDownloader(attempts = 2).download({ RangeResponse(0, 3, ByteArrayInputStream(byteArrayOf(1, 2, 3))) }, target, hash())
        }
        assertFalse(target.exists())
        assertFalse(File(tmp.root, "g.part").exists())
    }
}

class WorkerTest {
    private val machine = WorkerStateMachine(autoRestart = true, maxFailures = 3)
    private fun crash(s: WorkerStatus, uptime: Long = 10) = machine.next(s, WorkerEvent.Exited(1, uptime))
    private fun running() = machine.next(machine.next(WorkerStatus(), WorkerEvent.Start), WorkerEvent.Spawned)

    @Test fun backoffGrowsThenFails() {
        var s = crash(running())
        assertEquals(2_000L, s.retryDelayMs)
        repeat(2) { i ->
            s = machine.next(machine.next(s, WorkerEvent.RetryDue), WorkerEvent.Spawned)
            s = crash(s)
            if (i == 0) assertEquals(4_000L, s.retryDelayMs)
        }
        s = crash(machine.next(s, WorkerEvent.RetryDue))
        assertEquals(WorkerState.FAILED, s.state)
    }

    @Test fun userStopDoesNotRestart() {
        val stopping = machine.next(running(), WorkerEvent.Stop)
        assertEquals(WorkerState.STOPPED, crash(stopping).state)
        assertEquals(WorkerState.STOPPED, machine.next(crash(running()), WorkerEvent.Stop).state)
    }

    @Test fun stableRunResetsFailures() {
        assertEquals(1, crash(running().copy(failures = 3), uptime = 120_000).failures)
    }

    @Test fun offlineCrashesKeepRetryingWithoutFailing() {
        val onlineDefault = WorkerStateMachine(autoRestart = true)
        var s = onlineDefault.next(onlineDefault.next(WorkerStatus(), WorkerEvent.Start), WorkerEvent.Spawned)
        repeat(20) {
            s = onlineDefault.next(s, WorkerEvent.Exited(1, 10, offline = true))
            assertNotEquals(WorkerState.FAILED, s.state)
            assertEquals(WorkerState.BACKOFF, s.state)
            assertEquals(0, s.failures)
            assertEquals(60_000L, s.retryDelayMs)
            s = onlineDefault.next(onlineDefault.next(s, WorkerEvent.RetryDue), WorkerEvent.Spawned)
        }
        s = onlineDefault.next(s, WorkerEvent.Exited(1, 10))
        assertEquals(WorkerState.BACKOFF, s.state)
        assertNotEquals(WorkerState.FAILED, s.state)
    }

    @Test fun ninthOnlineCrashFails() {
        val onlineDefault = WorkerStateMachine(autoRestart = true)
        var s = onlineDefault.next(onlineDefault.next(WorkerStatus(), WorkerEvent.Start), WorkerEvent.Spawned)
        repeat(8) {
            s = onlineDefault.next(s, WorkerEvent.Exited(1, 10))
            assertNotEquals(WorkerState.FAILED, s.state)
            s = onlineDefault.next(onlineDefault.next(s, WorkerEvent.RetryDue), WorkerEvent.Spawned)
        }
        assertEquals(WorkerState.FAILED, onlineDefault.next(s, WorkerEvent.Exited(1, 10)).state)
    }

    @Test fun detectsDeadService() {
        assertEquals(Health.DEAD, HealthCheck.evaluate(true, false, false, 100))
        assertEquals(Health.STARTING, HealthCheck.evaluate(true, true, false, 100))
        assertEquals(Health.UNRESPONSIVE, HealthCheck.evaluate(true, true, false, 60_000))
        assertEquals(Health.STOPPED, HealthCheck.evaluate(false, false, false, 0))
    }

    @Test fun scheduleWrapsMidnight() {
        val night = ActiveWindow(22 * 60, 6 * 60)
        assertTrue(night.isActive(23 * 60)); assertTrue(night.isActive(0)); assertFalse(night.isActive(12 * 60))
    }

    @Test fun savedTelegramTokenOwnership() {
        fun uses(dir: String, id: Long, selected: Long, env: String = "", file: String = "") =
            BotTokens.usesSavedTelegramToken(dir, id, selected, env, file)
        assertTrue(uses("/root/bots/telegram", 1, 99))
        assertTrue(uses("/root/scripts/a", 5, 5))
        assertFalse(uses("/root/scripts/a", 5, 5, file = "BOT_TOKEN=own\n"))
        assertFalse(uses("/root/scripts/a", 5, 5, env = "BOT_TOKEN=own"))
        assertFalse(uses("/root/scripts/a", 5, 6))
        assertFalse(uses("/root/other", 5, 5))
    }
}

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun keepsNewestSevenAndForeignFiles() {
        val dir = tmp.newFolder()
        (1..10).forEach { File(dir, BackupRotation.fileName("202601%02d-000000".format(it))).writeText("x") }
        File(dir, "notes.txt").writeText("x")
        assertEquals(3, BackupRotation.rotate(dir).size)
        assertEquals(8, dir.list()!!.size)
        assertFalse(File(dir, "backup-20260101-000000.zip").exists())
    }

    private fun dir(name: String, content: String) = File(tmp.root, name).apply { mkdirs(); File(this, "f").writeText(content) }

    @Test fun rollsBackWhenSecondSwapFails() {
        val swaps = listOf(
            RestoreTransaction.Swap(dir("s1", "new1"), dir("t1", "old1")),
            RestoreTransaction.Swap(dir("s2", "new2"), dir("t2", "old2")),
        )
        val failing = RestoreTransaction(rename = { a, b -> if (a.name == "s2") false else a.renameTo(b) })
        assertThrows(IOException::class.java) { failing.apply(swaps) }
        assertEquals("old1", File(tmp.root, "t1/f").readText())
        assertEquals("old2", File(tmp.root, "t2/f").readText())
    }

    @Test fun appliesAllSwaps() {
        RestoreTransaction().apply(listOf(RestoreTransaction.Swap(dir("s", "new"), dir("t", "old"))))
        assertEquals("new", File(tmp.root, "t/f").readText())
        assertFalse(File(tmp.root, "t.before-restore").exists())
    }

    @Test fun skipsOnlyProjectNodeModulesInBackup() {
        assertTrue(NodeModules.skipInBackup("root/scripts/bot/node_modules"))
        assertTrue(NodeModules.skipInBackup("root/bots/whatsapp/node_modules"))
        assertFalse(NodeModules.skipInBackup("root/scripts/bot/vendor/y/node_modules"))
    }

    @Test fun findsWhatsAppSessionFoldersWithoutFollowingSymlinks() {
        val root = tmp.newFolder("bot")
        File(root, "sesi").mkdirs()
        File(root, "session").mkdirs()
        val auth = File(root, "auth").apply { mkdirs(); File(this, "creds.json").writeText("{\"account\":{}}") }
        File(root, "data").apply { mkdirs(); File(this, "creds.json").writeText("{}") }
        val outside = File(tmp.root, "outside").apply { mkdirs(); File(this, "creds.json").writeText("{\"account\":{}}") }
        JvmFs.symlink(outside.path, File(root, "linked"))
        val linkedCreds = File(root, "linkedcreds").apply { mkdirs() }
        JvmFs.symlink(File(outside, "creds.json").path, File(linkedCreds, "creds.json"))
        assertTrue(WhatsAppSessions.hasSession(root, JvmFs))
        assertEquals(setOf("sesi", "session", auth.name), WhatsAppSessions.sessionDirs(root, JvmFs).map { it.name }.toSet())
        val linkedRoot = File(tmp.root, "linked-root")
        JvmFs.symlink(root.path, linkedRoot)
        assertFalse(WhatsAppSessions.hasSession(linkedRoot, JvmFs))
        assertTrue(WhatsAppSessions.sessionDirs(linkedRoot, JvmFs).isEmpty())
    }
}

class TextTest {
    @Test fun parsesAptStatus() {
        assertEquals(AptProgress.Progress(true, 42, "Retrieving file 3 of 9"), AptProgress.parse("dlstatus:1:42.5:Retrieving file 3 of 9"))
        assertEquals(61, AptProgress.parse("pmstatus:libc6:arm64:61.0:Unpacking libc6")!!.percent)
        assertNull(AptProgress.parse("Reading package lists..."))
    }

    @Test fun redactsSecrets() {
        val token = "123456789:" + "A".repeat(35)
        for ((line, secret) in listOf(
            "bot $token ok" to token, "PASSWORD=hunter2" to "hunter2", "IDENTIFIED BY 'p w'" to "p w",
            "Pairing code: ABCD-1234" to "ABCD-1234", "from 6281234567890@s.whatsapp.net" to "6281234567890",
        )) assertFalse(line, Redactor.clean(line).contains(secret))
        assertEquals("listening on 127.0.0.1:8080", Redactor.clean("listening on 127.0.0.1:8080"))
    }

    @Test fun validatesInput() {
        assertFalse(Validate.isName("../x")); assertFalse(Validate.isDatabaseName("mysql"))
        assertFalse(Validate.isEnvKey("LD_PRELOAD")); assertTrue(Validate.isDestructiveSql("drop table a"))
        assertEquals("'a'\\''b'", Shell.quote("a'b"))
        assertThrows(IllegalArgumentException::class.java) { Nginx.site("x;rm", 8080, false) }
    }

    @Test fun secretsNeverInArgv() {
        val paths = ProotPaths("proot", "loader", "lib", "/r", "/t")
        val command = ProotCommand.build(paths, listOf("/bin/true"), env = mapOf("BOT_TOKEN" to "s3cret"))
        assertTrue(command.argv.none { "s3cret" in it })
        assertEquals("s3cret", command.env["BOT_TOKEN"])
    }
}

class ScriptTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun syntaxOk(script: String) {
        val process = ProcessBuilder("sh", "-c", "bash -n").redirectErrorStream(true).start()
        process.outputStream.use { it.write(script.toByteArray()) }
        val output = process.inputStream.bufferedReader().readText()
        assertEquals("$output\n$script", 0, process.waitFor())
        assertFalse(output, output.contains("here-document"))
    }

    @Test fun generatedScriptsAreValidShell() {
        for (lan in listOf(false, true)) ServiceKind.values().forEach { syntaxOk(it.startScript(lan)) }
        Preset.values().forEach { syntaxOk(it.installScript()); syntaxOk(it.removeScript()); syntaxOk(it.sizeScript()) }
        syntaxOk(ChrootCommand.script("/r o'ot", listOf("/bin/bash", "-c", "echo 'x'"), "/root", mapOf("A" to "b'c")))
    }

    @Test fun bundledBaileysVersionMatching() {
        val bundled = "6.7.24"
        listOf("6.7.18", "6.7.x", "~6.7.0", "^6.5.0", "*").forEach { assertTrue(it, NpmVersions.matches(bundled, it)) }
        listOf("^7.0.0", "7.0.0-rc.9", "6.8.0", "6.8.x", "latest", "npm:furina-baileys@1.0.5").forEach {
            assertFalse(it, NpmVersions.matches(bundled, it))
        }
    }

    private fun runFakeNpm(work: File, npmBody: String): Int {
        val bin = File(tmp.root, "bin").apply { mkdirs() }
        fun fake(name: String, body: String) {
            val file = File(bin, name)
            file.writeText("#!/bin/sh\n$body\n")
            assertTrue(file.setExecutable(true))
        }
        fake("npm", npmBody)
        fake("sleep", "exit 0")
        val builder = ProcessBuilder("sh", "-c", NpmInstallScript.script(File(tmp.root, "npm-cache").path))
        builder.directory(work)
        builder.redirectErrorStream(true)
        builder.environment()["PATH"] = bin.path + File.pathSeparator + builder.environment()["PATH"]
        builder.environment()["NPM_LOG"] = File(tmp.root, "npm.log").path
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertTrue("npm script failed unexpectedly: $output", output.isEmpty())
        return code
    }

    private fun oldProject(): File = File(tmp.root, "work").apply {
        mkdirs()
        File(this, "node_modules").apply { mkdirs(); File(this, "old.txt").writeText("old") }
        File(this, "package-lock.json").writeText("old-lock")
    }

    @Test fun npmInstallSuccessReplacesModulesAndCleansBackup() {
        val work = oldProject()
        File(work, "node_modules.trash").apply { mkdirs(); File(this, "stale.txt").writeText("stale") }
        File(work, "package-lock.json.trash").writeText("stale")
        val code = runFakeNpm(work, """
            echo called >> "${'$'}NPM_LOG"
            mkdir -p node_modules
            echo new > node_modules/new.txt
            echo new-lock > package-lock.json
            exit 0
        """.trimIndent())
        assertEquals(0, code)
        assertEquals("new", File(work, "node_modules/new.txt").readText().trim())
        assertFalse(File(work, "node_modules/old.txt").exists())
        assertEquals("new-lock", File(work, "package-lock.json").readText().trim())
        assertFalse(File(work, "node_modules.bak").exists())
        assertFalse(File(work, "package-lock.json.bak").exists())
        assertFalse(File(work, "node_modules.trash").exists())
        assertFalse(File(work, "package-lock.json.trash").exists())
        assertEquals(1, File(tmp.root, "npm.log").readLines().size)
    }

    @Test fun npmInstallFailureRestoresOldModules() {
        val work = oldProject()
        File(work, "node_modules.trash").apply { mkdirs(); File(this, "stale.txt").writeText("stale") }
        File(work, "package-lock.json.trash").writeText("stale")
        val code = runFakeNpm(work, """
            echo called >> "${'$'}NPM_LOG"
            mkdir -p node_modules
            echo partial > node_modules/partial.txt
            echo partial-lock > package-lock.json
            exit 7
        """.trimIndent())
        assertEquals(7, code)
        assertEquals("old", File(work, "node_modules/old.txt").readText())
        assertFalse(File(work, "node_modules/partial.txt").exists())
        assertEquals("old-lock", File(work, "package-lock.json").readText())
        assertFalse(File(work, "node_modules.bak").exists())
        assertFalse(File(work, "package-lock.json.bak").exists())
        assertFalse(File(work, "node_modules.trash").exists())
        assertFalse(File(work, "package-lock.json.trash").exists())
        assertEquals(3, File(tmp.root, "npm.log").readLines().size)
    }

    @Test fun npmInstallFailureAfterInterruptedRunRestoresIntactBackup() {
        val work = tmp.newFolder("work")
        File(work, "node_modules.bak").apply { mkdirs(); File(this, "old.txt").writeText("old") }
        File(work, "package-lock.json.bak").writeText("old-lock")
        File(work, "node_modules").apply { mkdirs(); File(this, "partial.txt").writeText("partial") }
        File(work, "package-lock.json").writeText("partial-lock")
        File(work, "node_modules.trash").mkdirs()
        val code = runFakeNpm(work, """
            echo called >> "${'$'}NPM_LOG"
            mkdir -p node_modules
            echo partial > node_modules/partial.txt
            echo partial-lock > package-lock.json
            exit 9
        """.trimIndent())
        assertEquals(9, code)
        assertEquals("old", File(work, "node_modules/old.txt").readText())
        assertFalse(File(work, "node_modules/partial.txt").exists())
        assertEquals("old-lock", File(work, "package-lock.json").readText())
        assertFalse(File(work, "node_modules.bak").exists())
        assertFalse(File(work, "package-lock.json.bak").exists())
        assertFalse(File(work, "node_modules.trash").exists())
    }
}

class PairingLogTest {
    @Test fun pairingCodeIsRedacted() {
        assertEquals("Pairing code: [hidden]", Redactor.clean("Pairing code: A1B2C3D4"))
        assertEquals("KODE PAIRING: [hidden]", Redactor.clean("KODE PAIRING: A1B2-C3D4"))
        assertEquals("kode pairing [hidden]", Redactor.clean("kode pairing A1B2-C3D4"))
    }
}

class LinkEmulationTest {
    private val paths = ProotPaths("proot", "loader", "lib", "/r", "/t")
    @Test fun linkEmulationIsOnUnlessDisabled() {
        assertTrue("--link2symlink" in ProotCommand.build(paths, listOf("/bin/true")).argv)
        assertFalse("--link2symlink" in ProotCommand.build(paths, listOf("/bin/true"), env = mapOf("PONDOK_L2S" to "0")).argv)
    }
}

class TreeImportTest {
    @get:Rule val tmp = TemporaryFolder()
    private class Node(override val name: String, val text: String? = null, val kids: List<Node> = emptyList()) : SourceNode {
        override val isDirectory = text == null
        override fun children(): List<SourceNode> = kids
        override fun open() = ByteArrayInputStream(text!!.toByteArray())
    }

    @Test fun copiesNestedFoldersAndSkips() {
        val dest = tmp.newFolder()
        val tree = Node("p", kids = listOf(Node("src", kids = listOf(Node("a.js", "1"))), Node("node_modules", kids = listOf(Node("x", "2")))))
        assertEquals(1, TreeImport.copy(tree, dest, JvmFs, skip = { it == "node_modules" }))
        assertEquals("1", File(dest, "src/a.js").readText())
        assertFalse(File(dest, "node_modules").exists())
    }

    @Test fun rejectsBadNamesAndOversize() {
        for (bad in listOf("..", "a/b")) assertThrows(UnsafePathException::class.java) {
            TreeImport.copy(Node("p", kids = listOf(Node(bad, "x"))), tmp.newFolder(), JvmFs)
        }
        assertThrows(IOException::class.java) {
            TreeImport.copy(Node("p", kids = listOf(Node("a", "12345"))), tmp.newFolder(), JvmFs, ExtractLimits(maxBytes = 2))
        }
    }

    @Test fun skipsOnlyProjectNodeModulesInFolder() {
        val dest = tmp.newFolder()
        val tree = Node("p", kids = listOf(
            Node("node_modules", kids = listOf(Node("a", "top"))),
            Node("vendor", kids = listOf(Node("y", kids = listOf(Node("node_modules", kids = listOf(Node("a", "nested"))))))),
        ))
        assertEquals(1, TreeImport.copy(tree, dest, JvmFs, skip = { NodeModules.skipInFolder(it) }))
        assertFalse(File(dest, "node_modules/a").exists())
        assertEquals("nested", File(dest, "vendor/y/node_modules/a").readText())
    }
}

class ProcessTreeTest {
    private fun info(pid: Int, parent: Int, tracer: Int = 0, marked: Boolean = false) = ProcessTree.Info(pid, parent, tracer, marked)

    @Test fun includesReparentedTraceesAndSkipsOthers() {
        val found = ProcessTree.select(listOf(
            info(10, 1, marked = true), info(11, 10, tracer = 10), info(12, 1, tracer = 10), info(13, 12), info(99, 1),
        ), self = 1)
        assertEquals(setOf(10), found.tracers)
        assertEquals(setOf(11, 12, 13), found.others)
    }

    @Test fun findsAndKillsARealProcessTree() {
        val builder = ProcessBuilder("sh", "-c", "sleep 30 & sleep 30 & wait")
        builder.environment()["PONDOK_JOB"] = "unit-test-job"
        val process = builder.start()
        fun find() = ProcessTree.select(ProcessTree.scan(File("/proc"), "PONDOK_JOB=unit-test-job"), self = -1).all
        var found = find()
        repeat(50) { if (found.size < 3) { Thread.sleep(50); found = find() } }
        assertEquals(3, found.size)
        found.forEach { ProcessBuilder("kill", "-9", "$it").start().waitFor() }
        process.waitFor()
        repeat(50) { if (find().isNotEmpty()) Thread.sleep(50) }
        assertTrue(find().isEmpty())
    }

    @Test fun filtersNoise() {
        assertFalse(LogFilter.keep("proot warning: can't canonicalize /x"))
        assertTrue(LogFilter.keep("Server listening on 127.0.0.1 port 2222."))
    }

    @Test fun freeNames() {
        val taken = setOf("a.jpg", "a (2).jpg", "folder")
        assertEquals("a (3).jpg", Names.free("a.jpg") { it in taken })
        assertEquals("folder (2)", Names.free("folder") { it in taken })
    }
}

class ZipSkipTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun skippedEntriesDoNotCountAgainstTheLimit() {
        val dest = tmp.newFolder()
        val input = zip("node_modules/a" to "", "node_modules/b" to "", "index.js" to "x")
        SafeZip.extract(input, dest, JvmFs, ExtractLimits(maxEntries = 1)) { "node_modules" in it.split('/') }
        assertTrue(File(dest, "index.js").exists())
    }

    @Test fun skipsOnlyProjectNodeModulesInZip() {
        val dest = tmp.newFolder()
        val input = zip(
            "node_modules/a" to "top",
            "bot/node_modules/a" to "wrapped",
            "bot/vendor/y/node_modules/a" to "nested",
        )
        SafeZip.extract(input, dest, JvmFs, skip = { NodeModules.skipInZip(it) })
        assertFalse(File(dest, "node_modules/a").exists())
        assertFalse(File(dest, "bot/node_modules/a").exists())
        assertEquals("nested", File(dest, "bot/vendor/y/node_modules/a").readText())
    }
}

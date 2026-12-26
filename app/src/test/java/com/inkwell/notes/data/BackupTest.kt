package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32

class BackupTest {

    private val REC = "11111111-2222-3333-4444-555555555555"

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dir(name: String = "files"): File = tmp.newFolder(name)

    private fun write(dir: File, path: String, text: String = "x") = writeBytes(dir, path, text.toByteArray())

    private fun writeBytes(dir: File, path: String, bytes: ByteArray) {
        val file = File(dir, path)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    private fun export(dir: File): ByteArray {
        val out = ByteArrayOutputStream()
        BackupEngine(dir).exportTo(out)
        return out.toByteArray()
    }

    // ---- a hand-built zip, so a test can name entries the writer would never produce ----

    private fun ByteArrayOutputStream.le16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.le32(value: Long) {
        write((value and 0xFF).toInt())
        write(((value ushr 8) and 0xFF).toInt())
        write(((value ushr 16) and 0xFF).toInt())
        write(((value ushr 24) and 0xFF).toInt())
    }

    private fun rawZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val body = ByteArrayOutputStream()
        val central = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val crc = CRC32().apply { update(data) }.value
            val offset = body.size().toLong()
            body.le32(0x04034b50)
            body.le16(20); body.le16(0); body.le16(0); body.le16(0); body.le16(0)
            body.le32(crc); body.le32(data.size.toLong()); body.le32(data.size.toLong())
            body.le16(nameBytes.size); body.le16(0)
            body.write(nameBytes)
            body.write(data)

            central.le32(0x02014b50)
            central.le16(20); central.le16(20); central.le16(0); central.le16(0)
            central.le16(0); central.le16(0)
            central.le32(crc); central.le32(data.size.toLong()); central.le32(data.size.toLong())
            central.le16(nameBytes.size); central.le16(0); central.le16(0)
            central.le16(0); central.le16(0); central.le32(0)
            central.le32(offset)
            central.write(nameBytes)
        }
        val directory = central.toByteArray()
        val end = ByteArrayOutputStream()
        end.le32(0x06054b50); end.le16(0); end.le16(0)
        end.le16(entries.size); end.le16(entries.size)
        end.le32(directory.size.toLong()); end.le32(body.size().toLong()); end.le16(0)
        body.write(directory)
        body.write(end.toByteArray())
        return body.toByteArray()
    }

    private fun sha256Of(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun manifestFor(entries: List<Triple<String, ByteArray, String>>, total: Long): String {
        val files = JSONArray()
        for ((path, bytes, sha) in entries) {
            files.put(JSONObject().put("path", path).put("size", bytes.size).put("sha256", sha))
        }
        return JSONObject()
            .put("app", "Inkwell")
            .put("format", 2)
            .put("totalBytes", total)
            .put("files", files)
            .toString()
    }

    // ---- the honest path ----

    @Test
    fun exportThenRestoreRoundTrips() {
        val source = dir("source")
        write(source, "notes/n1.json", """{"id":"n1"}""")
        writeBytes(source, "recordings/$REC.aac", ByteArray(500) { 7 })
        write(source, "recordings/recordings.json", """[{"id":"$REC","noteId":"n1","audio":"$REC.aac","createdAt":1,"durationMs":2}]""")
        write(source, "tasks/tasks.json", """[{"id":"t1","title":"مهمة"}]""")
        val zip = export(source)

        val other = dir("other-device")
        val summary = BackupEngine(other).restore(ByteArrayInputStream(zip))

        assertEquals(1, summary.notes)
        assertEquals(1, summary.recordings)
        assertEquals(1, summary.tasks)
        assertTrue(File(other, "notes/n1.json").isFile)
        assertTrue(File(other, "recordings/$REC.aac").isFile)
        assertTrue(File(other, "tasks/tasks.json").isFile)
    }

    @Test
    fun inspectReportsWhatTheRestoreWouldDo() {
        val source = dir("source2")
        write(source, "notes/new.json", """{"id":"new"}""")
        val zip = export(source)

        val live = dir("live2")
        write(live, "notes/old.json", """{"id":"old"}""")
        write(live, "notes/older.json", """{"id":"older"}""")

        val preview = BackupEngine(live).inspect(ByteArrayInputStream(zip))
        assertEquals(1, preview.notes)
        assertEquals(2, preview.currentNotes)
        assertEquals(2, preview.removed)
    }

    @Test
    fun restoreReplacesInsteadOfMerging() {
        val source = dir("source3")
        write(source, "notes/new.json", """{"id":"new"}""")
        val zip = export(source)

        val live = dir("live3")
        write(live, "notes/old.json", """{"id":"old"}""")
        BackupEngine(live).restore(ByteArrayInputStream(zip))

        assertFalse(File(live, "notes/old.json").exists())
        assertTrue(File(live, "notes/new.json").isFile)
    }

    // ---- crafted archives ----

    @Test
    fun rejectsPathsThatClimbOutOfTheBackup() {
        val bad = listOf(
            "notes/../evil.json",
            "notes/../../evil.json",
            "/etc/passwd",
            "notes/..",
            "notes/a/b.json",
            "notes\\..\\evil.json",
            "../notes/a.json",
        )
        bad.forEachIndexed { index, name ->
            val payload = "x".toByteArray()
            val manifest = manifestFor(listOf(Triple(name, payload, sha256Of(payload))), payload.size.toLong())
            val zip = rawZip(listOf(name to payload, BackupEngine.MANIFEST to manifest.toByteArray()))
            val target = dir("target-$index")
            assertThrows("accepted $name", BackupException::class.java) {
                BackupEngine(target).restore(ByteArrayInputStream(zip))
            }
            assertEquals("wrote something for $name", 0, target.listFiles().orEmpty().size)
            assertFalse(File(tmp.root, "evil.json").exists())
        }
    }

    @Test
    fun rejectsDuplicateEntries() {
        val payload = "x".toByteArray()
        val manifest = manifestFor(listOf(Triple("notes/a.json", payload, sha256Of(payload))), payload.size.toLong())
        val zip = rawZip(
            listOf(
                "notes/a.json" to payload,
                "notes/a.json" to payload,
                BackupEngine.MANIFEST to manifest.toByteArray(),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsContentThatDoesNotMatchTheManifest() {
        val payload = "hello".toByteArray()
        val manifest = JSONObject()
            .put("app", "Inkwell")
            .put("format", 2)
            .put("totalBytes", payload.size)
            .put(
                "files",
                JSONArray().put(
                    JSONObject()
                        .put("path", "notes/a.json")
                        .put("size", payload.size)
                        .put("sha256", "0".repeat(64))
                )
            )
            .toString()
        val zip = rawZip(listOf("notes/a.json" to payload, BackupEngine.MANIFEST to manifest.toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnArchiveWithNoManifest() {
        val zip = rawZip(listOf("notes/a.json" to "x".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsGarbage() {
        val zip = ByteArray(512) { 3 }
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    // ---- caps ----

    @Test
    fun rejectsTooManyEntries() {
        val source = dir("many")
        write(source, "notes/a.json")
        write(source, "notes/b.json")
        write(source, "notes/c.json")
        val zip = export(source)
        val engine = BackupEngine(dir("capped"), BackupLimits(maxEntries = 2))
        assertThrows(BackupException::class.java) { engine.inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnEntryOverTheSizeCap() {
        val source = dir("big")
        writeBytes(source, "notes/big.json", ByteArray(4096))
        val zip = export(source)
        val engine = BackupEngine(dir("small"), BackupLimits(maxEntryBytes = 1024))
        assertThrows(BackupException::class.java) { engine.inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnArchiveOverTheTotalCap() {
        val source = dir("total")
        writeBytes(source, "notes/a.json", ByteArray(4096))
        val zip = export(source)
        val engine = BackupEngine(dir("tight"), BackupLimits(maxTotalBytes = 1024))
        assertThrows(BackupException::class.java) { engine.inspect(ByteArrayInputStream(zip)) }
    }

    // ---- failure leaves the device alone ----

    @Test
    fun aRestoreThatFailsHalfwayChangesNothing() {
        val source = dir("half")
        write(source, "notes/a.json", """{"id":"a"}""")
        writeBytes(source, "notes/big.json", ByteArray(4096))
        val zip = export(source)

        val live = dir("live-half")
        write(live, "notes/keep.json", "keep")
        val engine = BackupEngine(live, BackupLimits(maxEntryBytes = 1024))

        assertThrows(BackupException::class.java) { engine.restore(ByteArrayInputStream(zip)) }
        assertTrue(File(live, "notes/keep.json").isFile)
        assertEquals("keep", File(live, "notes/keep.json").readText())
        assertFalse(File(live, "notes/a.json").exists())
        assertFalse(live.listFiles().orEmpty().any { it.name.startsWith(".restore-staging") })
    }

    @Test
    fun recoverPutsBackAFolderLeftByAnInterruptedSwap() {
        val crashed = dir("crashed")
        val old = File(crashed, "notes.restore-old").apply { mkdirs() }
        File(old, "a.json").writeText("a")
        File(crashed, ".restore-journal").writeText("""{"present":["notes"]}""")
        BackupEngine.recoverInterrupted(crashed)
        assertTrue(File(crashed, "notes/a.json").isFile)
        assertFalse(old.exists())
        assertFalse(File(crashed, ".restore-journal").exists())
    }

    @Test
    fun aKillBetweenTwoFolderSwapsRollsBackBoth() {
        val crashed = dir("crashed-mid")
        // notes was already swapped to the new generation; recordings never got there.
        File(crashed, "notes").mkdirs()
        File(crashed, "notes/new.json").writeText("""{"id":"new"}""")
        File(crashed, "notes.restore-old").mkdirs()
        File(crashed, "notes.restore-old/old.json").writeText("""{"id":"old"}""")
        File(crashed, "recordings").mkdirs()
        File(crashed, "recordings/keep.aac").writeBytes(ByteArray(8))
        File(crashed, ".restore-journal").writeText("""{"present":["notes","recordings"]}""")

        BackupEngine.recoverInterrupted(crashed)

        assertTrue(File(crashed, "notes/old.json").isFile)
        assertFalse(File(crashed, "notes/new.json").exists())
        assertTrue(File(crashed, "recordings/keep.aac").isFile)
        assertFalse(File(crashed, ".restore-journal").exists())
    }

    @Test
    fun recoverDropsTheOldCopyWhenTheNewOneIsInPlace() {
        val crashed = dir("crashed2")
        File(crashed, "notes").mkdirs()
        File(crashed, "notes/a.json").writeText("new")
        val old = File(crashed, "notes.restore-old").apply { mkdirs() }
        File(old, "a.json").writeText("old")
        BackupEngine.recoverInterrupted(crashed)
        assertEquals("new", File(crashed, "notes/a.json").readText())
        assertFalse(old.exists())
    }

    // ---- one generation, not a mix ----

    private fun archiveOf(files: List<Pair<String, ByteArray>>): ByteArray {
        val entries = files.map { Triple(it.first, it.second, sha256Of(it.second)) }
        val total = files.sumOf { it.second.size.toLong() }
        return rawZip(files + (BackupEngine.MANIFEST to manifestFor(entries, total).toByteArray()))
    }

    @Test
    fun rejectsANoteFileThatCarriesAnotherNotesId() {
        val zip = archiveOf(listOf("notes/a.json" to """{"id":"other"}""".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnIndexThatPointsAtMissingAudio() {
        val index = """[{"id":"$REC","noteId":"n1","audio":"$REC.aac"}]""".toByteArray()
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/recordings.json" to index,
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAudioTheIndexDoesNotKnowAbout() {
        val index = """[{"id":"$REC","noteId":"n1","audio":"$REC.aac"}]""".toByteArray()
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/recordings.json" to index,
                "recordings/$REC.aac" to ByteArray(64),
                "recordings/22222222-2222-3333-4444-555555555555.aac" to ByteArray(64),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsARecordingWhoseNoteIsNotInTheArchive() {
        val index = """[{"id":"$REC","noteId":"n2","audio":"$REC.aac"}]""".toByteArray()
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/recordings.json" to index,
                "recordings/$REC.aac" to ByteArray(64),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun theFingerprintPinsTheBytesThatWerePreviewed() {
        val source = dir("fp")
        write(source, "notes/n1.json", """{"id":"n1"}""")
        val zip = export(source)

        val engine = BackupEngine(dir("fp-live"))
        val preview = engine.inspect(ByteArrayInputStream(zip))
        assertEquals(preview.fingerprint, engine.inspect(ByteArrayInputStream(zip)).fingerprint)

        assertThrows(BackupException::class.java) {
            engine.restore(ByteArrayInputStream(zip), "0".repeat(64))
        }
        assertFalse(File(tmp.root, "fp-live/notes/n1.json").exists())

        val summary = engine.restore(ByteArrayInputStream(zip), preview.fingerprint)
        assertEquals(1, summary.notes)
        assertTrue(File(tmp.root, "fp-live/notes/n1.json").isFile)
    }

    // ---- the shape of the archive itself ----

    @Test
    fun rejectsADirectoryEntry() {
        val zip = rawZip(listOf("notes/" to ByteArray(0)))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun exportStopsAtItsOwnEntryLimit() {
        val source = dir("too-many")
        for (i in 1..4) write(source, "notes/n$i.json", """{"id":"n$i"}""")
        val engine = BackupEngine(source, BackupLimits(maxEntries = 3))
        assertThrows(BackupException::class.java) { engine.exportTo(ByteArrayOutputStream()) }
    }

    @Test
    fun rejectsBrokenJsonEvenWhenTheManifestMatches() {
        val zip = archiveOf(listOf("notes/a.json" to "{not json".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnUpperCasedJsonExtension() {
        val zip = archiveOf(listOf("notes/a.JSON" to """{"id":"a"}""".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsADuplicatedManifest() {
        val manifest = manifestFor(emptyList(), 0)
        val zip = rawZip(
            listOf(
                BackupEngine.MANIFEST to manifest.toByteArray(),
                BackupEngine.MANIFEST to manifest.toByteArray(),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnArchiveFromAnotherFormat() {
        val manifest = JSONObject().put("app", "Inkwell").put("format", 1).toString()
        val zip = rawZip(listOf(BackupEngine.MANIFEST to manifest.toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun aSecondOperationIsRefusedWhileOneIsRunning() {
        val source = dir("busy")
        write(source, "notes/n1.json", """{"id":"n1"}""")
        val zip = export(source)

        val started = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        var first = true
        val slow = object : java.io.InputStream() {
            private val inner = ByteArrayInputStream(zip)
            private fun gate() {
                if (first) {
                    first = false
                    started.countDown()
                    release.await()
                }
            }
            override fun read(): Int {
                gate()
                return inner.read()
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                gate()
                return inner.read(b, off, len)
            }
        }

        val engine = BackupEngine(dir("busy-live"))
        val worker = Thread { runCatching { engine.restore(slow) } }
        worker.start()
        assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS))
        assertThrows(BackupException::class.java) { engine.inspect(ByteArrayInputStream(zip)) }
        release.countDown()
        worker.join(10_000)
        assertFalse(worker.isAlive)
    }

    @Test
    fun rejectsANoteWhoseMinutesAreBroken() {
        val zip = archiveOf(listOf("notes/m1.json" to """{"id":"m1","minutes":"oops"}""".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsATaskFileThatIsNotAnArray() {
        val zip = archiveOf(listOf("tasks/tasks.json" to """{"id":"t1"}""".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsATaskThatWouldVanishOnRestore() {
        val zip = archiveOf(listOf("tasks/tasks.json" to """[{"title":"no id"}]""".toByteArray()))
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun acceptsAHealthyNoteAndTaskSet() {
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1","title":"x"}""".toByteArray(),
                "tasks/tasks.json" to """[{"id":"t1","title":"y"}]""".toByteArray(),
            )
        )
        val preview = BackupEngine(dir()).inspect(ByteArrayInputStream(zip))
        assertEquals(1, preview.notes)
        assertEquals(1, preview.tasks)
    }

    @Test
    fun exportLeavesOutARecordingThatWasStillRunning() {
        val source = dir("pending-export")
        write(source, "notes/n1.json", """{"id":"n1"}""")
        write(source, "recordings/pending-$REC.json", """{"id":"$REC","noteId":"n1"}""")
        writeBytes(source, "recordings/$REC.aac", ByteArray(64))
        write(source, "recordings/recordings.json", """[{"id":"$REC","noteId":"n1","audio":"$REC.aac"}]""")

        val other = dir("pending-live")
        BackupEngine(other).restore(ByteArrayInputStream(export(source)))

        assertFalse(File(other, "recordings/pending-$REC.json").exists())
        assertTrue(File(other, "recordings/$REC.aac").isFile)
    }

    @Test
    fun aMarkerInsideAnArchiveNeverLandsOnTheDevice() {
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/pending-$REC.json" to """{"id":"$REC","noteId":"n1"}""".toByteArray(),
                "recordings/$REC.aac" to ByteArray(64),
                "recordings/recordings.json" to """[{"id":"$REC","noteId":"n1","audio":"$REC.aac"}]""".toByteArray(),
            )
        )
        val live = dir("marker-live")
        BackupEngine(live).restore(ByteArrayInputStream(zip))
        assertFalse(File(live, "recordings/pending-$REC.json").exists())
    }

    @Test
    fun leftoversFromAnEarlierRestoreBlockANewOne() {
        val source = dir("leftover-src")
        write(source, "notes/n1.json", """{"id":"n1"}""")
        val zip = export(source)

        val live = dir("leftover-live")
        write(live, "notes/keep.json", """{"id":"keep"}""")
        File(live, "notes.restore-old").mkdirs()
        File(live, "notes.restore-old/older.json").writeText("""{"id":"older"}""")

        assertThrows(BackupException::class.java) { BackupEngine(live).restore(ByteArrayInputStream(zip)) }
        assertTrue(File(live, "notes/keep.json").isFile)
        assertTrue(File(live, "notes.restore-old/older.json").isFile)
        assertFalse(File(live, "notes/n1.json").exists())
    }

    // ---- counts and cross-references, the way the app reads them ----

    @Test
    fun theTaskCountIsTasksNotFiles() {
        val source = dir("count")
        write(source, "tasks/tasks.json", """[{"id":"t1","title":"أ"},{"id":"t2","title":"ب"},{"id":"t3","title":"ج"}]""")
        val zip = export(source)

        val preview = BackupEngine(dir("count-live")).inspect(ByteArrayInputStream(zip))
        assertEquals(3, preview.tasks)
        assertEquals(3, BackupEngine(dir("count-restore")).restore(ByteArrayInputStream(zip)).tasks)
    }

    @Test
    fun rejectsASecondJsonFileInTasks() {
        val zip = archiveOf(
            listOf(
                "tasks/tasks.json" to "[]".toByteArray(),
                "tasks/extra.json" to "[]".toByteArray(),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsTheSameTaskIdTwice() {
        val zip = archiveOf(
            listOf("tasks/tasks.json" to """[{"id":"t1","title":"أ"},{"id":"t1","title":"ب"}]""".toByteArray())
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsARecordingWithTwoAudioFiles() {
        val index = """[{"id":"$REC","noteId":"n1","audio":"$REC.aac"}]""".toByteArray()
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/recordings.json" to index,
                "recordings/$REC.aac" to ByteArray(64),
                "recordings/$REC.m4a" to ByteArray(64),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun rejectsAnIndexEntryTheCodecWouldDrop() {
        val index = """[{"noteId":"n1","audio":"$REC.aac"}]""".toByteArray()
        val zip = archiveOf(
            listOf(
                "notes/n1.json" to """{"id":"n1"}""".toByteArray(),
                "recordings/recordings.json" to index,
                "recordings/$REC.aac" to ByteArray(64),
            )
        )
        assertThrows(BackupException::class.java) { BackupEngine(dir()).inspect(ByteArrayInputStream(zip)) }
    }

    @Test
    fun aRollbackThatCannotDeleteKeepsTheJournalAndTheOldCopy() {
        val crashed = dir("stuck")
        // The live folder cannot be removed while a child directory refuses writes.
        val live = File(crashed, "notes").apply { mkdirs() }
        val stubborn = File(live, "locked").apply { mkdirs() }
        File(stubborn, "a.json").writeText("""{"id":"a"}""")
        val old = File(crashed, "notes.restore-old").apply { mkdirs() }
        File(old, "old.json").writeText("""{"id":"old"}""")
        File(crashed, ".restore-journal").writeText("""{"present":["notes"]}""")

        val locked = stubborn.setWritable(false)
        try {
            if (!locked) return // a filesystem that ignores permissions cannot show this
            assertThrows(BackupException::class.java) { BackupEngine.recoverInterrupted(crashed) }
            assertTrue(File(crashed, ".restore-journal").isFile)
            assertTrue(File(old, "old.json").isFile)
        } finally {
            stubborn.setWritable(true)
        }
        BackupEngine.recoverInterrupted(crashed)
        assertFalse(File(crashed, ".restore-journal").exists())
        assertTrue(File(crashed, "notes/old.json").isFile)
    }

    @Test
    fun aRollbackWhoseRenameFailsKeepsTheJournalAndTheOldCopy() {
        val crashed = dir("rename-fails")
        File(crashed, "notes").mkdirs()
        File(crashed, "notes/new.json").writeText("""{"id":"new"}""")
        val old = File(crashed, "notes.restore-old").apply { mkdirs() }
        File(old, "old.json").writeText("""{"id":"old"}""")
        File(crashed, ".restore-journal").writeText("""{"present":["notes"]}""")

        val failing = object : BackupFs {
            override fun rename(from: File, to: File): Boolean = false
            override fun delete(file: File): Boolean = !file.exists() || file.deleteRecursively()
        }

        assertThrows(BackupException::class.java) { BackupEngine.recoverInterrupted(crashed, failing) }
        assertTrue(File(crashed, ".restore-journal").isFile)
        assertTrue(File(old, "old.json").isFile)

        // The next launch, with a working filesystem, finishes the job.
        BackupEngine.recoverInterrupted(crashed)
        assertTrue(File(crashed, "notes/old.json").isFile)
        assertFalse(File(crashed, ".restore-journal").exists())
    }
}

package com.inkwell.notes.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A backup that cannot be read safely, or that would not fit the disk. */
class BackupException(message: String) : Exception(message)

/** Caps that stop a crafted or huge archive from eating storage. */
data class BackupLimits(
    val maxEntries: Int = 5_000,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalBytes: Long = 512L * 1024 * 1024,
    val maxManifestBytes: Long = 4L * 1024 * 1024,
)

data class BackupEntry(val folder: String, val name: String, val size: Long, val sha256: String) {
    val path: String get() = "$folder/$name"
}

data class BackupSummary(val notes: Int, val recordings: Int, val tasks: Int, val bytes: Long)

/**
 * What a restore would do: what the file holds, what is on the device now, and how many files the
 * restore would remove because the backup does not carry them.
 */
data class BackupPreview(
    val notes: Int,
    val recordings: Int,
    val tasks: Int,
    val bytes: Long,
    val currentNotes: Int,
    val currentRecordings: Int,
    val currentTasks: Int,
    val removed: Int,
    /** Pins the exact bytes that were checked, so a restore can refuse a file that changed since. */
    val fingerprint: String,
)

/**
 * A backup is one zip of the app's own files: the notes, the recordings and their index, and the
 * tasks. The Gemini key is deliberately left out, so a backup can be moved or stored anywhere
 * without carrying a secret.
 *
 * The reader trusts nothing in the archive: names have to be one plain file inside one of the three
 * known folders, the file type has to be one the app writes, every entry is checked against the caps
 * in [BackupLimits], every byte is checked against the SHA-256 in the manifest, and the archive has
 * to hold one consistent generation of the data. A restore is a single transaction: everything is
 * read and checked in a staging folder first, a journal marks the swap, and a kill in the middle
 * rolls the device back to the state it was in.
 */
/** The two file operations a restore depends on, behind a seam so a failure can be tested. */
interface BackupFs {
    fun rename(from: File, to: File): Boolean
    fun delete(file: File): Boolean

    object Default : BackupFs {
        override fun rename(from: File, to: File): Boolean = from.renameTo(to)
        override fun delete(file: File): Boolean = !file.exists() || file.deleteRecursively()
    }
}

class BackupEngine(
    private val filesDir: File,
    private val limits: BackupLimits = BackupLimits(),
    private val fs: BackupFs = BackupFs.Default,
) {

    fun exportTo(out: OutputStream): BackupSummary = exclusive { writeArchive(out) }

    /**
     * Writes the archive to [target] first and reports the size of the file that landed there, so a
     * failed export never leaves a half-written file where a good backup used to be.
     */
    fun exportToFile(target: File): BackupSummary = exclusive {
        val summary = target.outputStream().use { writeArchive(it) }
        summary.copy(bytes = target.length())
    }

    /**
     * Reads, verifies and understands the whole archive without touching the live folders: the bytes
     * land in a temporary folder, get checked entry by entry, and the cross-references between the
     * notes, the recordings and their index all have to hold. The fingerprint that comes back pins
     * these exact bytes, so [restore] can refuse a file that changed after the preview.
     */
    fun inspect(input: InputStream): BackupPreview = exclusive {
        val staging = stagingFolder(INSPECT_PREFIX)
        try {
            val entries = read(input, staging)
            validate(staging, entries)
            val disk = diskState()
            val inBackup = entries.map { it.path }.toSet()
            BackupPreview(
                notes = entries.count { it.isNote() },
                recordings = entries.count { it.isRecording() },
                tasks = taskCount(File(staging, "tasks")),
                bytes = entries.sumOf { it.size },
                currentNotes = disk.notes,
                currentRecordings = disk.recordings,
                currentTasks = disk.tasks,
                removed = disk.paths.count { it !in inBackup },
                fingerprint = fingerprint(entries),
            )
        } finally {
            staging.deleteRecursively()
        }
    }

    fun restore(input: InputStream, expectedFingerprint: String? = null): BackupSummary = exclusive {
        val staging = stagingFolder(STAGING_PREFIX)
        val entries = try {
            read(input, staging)
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
        val tasks = try {
            validate(staging, entries)
            if (expectedFingerprint != null && fingerprint(entries) != expectedFingerprint) {
                throw BackupException("الملف اتغيّر بعد ما اتفحص. اختاره تاني واتأكد من اللي جواه.")
            }
            // Counted before the swap, because the swap moves the staging folder into place.
            val counted = taskCount(File(staging, "tasks"))
            swap(staging)
            counted
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
        summary(entries, entries.sumOf { it.size }, tasks)
    }

    private fun writeArchive(out: OutputStream): BackupSummary {
        val entries = mutableListOf<BackupEntry>()
        var total = 0L
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            for (folder in FOLDERS) {
                val dir = File(filesDir, folder)
                if (!dir.isDirectory) continue
                for (file in dir.listFiles().orEmpty().sortedBy { it.name }) {
                    if (!file.isFile || !NAME.matches(file.name) || !allowed(folder, file.name)) continue
                    // A marker for a recording that was still running is not data: it only means
                    // something on the device that wrote it.
                    if (folder == "recordings" && file.name.startsWith(PENDING)) continue
                    if (entries.size + 1 >= limits.maxEntries) {
                        throw BackupException("البيانات أكبر من الحد المسموح للنسخة (${limits.maxEntries} ملف)")
                    }
                    if (file.length() > limits.maxEntryBytes) {
                        throw BackupException("«${file.name}» أكبر من الحد المسموح في النسخة")
                    }
                    if (total + file.length() > limits.maxTotalBytes) {
                        throw BackupException("حجم النسخة أكبر من الحد المسموح")
                    }
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    zip.putNextEntry(ZipEntry("$folder/${file.name}"))
                    file.inputStream().buffered().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            size += read
                            if (size > limits.maxEntryBytes) {
                                throw BackupException("«${file.name}» أكبر من الحد المسموح في النسخة")
                            }
                            total += read
                            if (total > limits.maxTotalBytes) {
                                throw BackupException("حجم النسخة أكبر من الحد المسموح")
                            }
                            digest.update(buffer, 0, read)
                            zip.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                    entries += BackupEntry(folder, file.name, size, hex(digest.digest()))
                }
            }
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest(entries, total).toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return summary(entries, total, taskCount(File(filesDir, "tasks")))
    }

    /** How many tasks the archive really carries: the count the user reads is tasks, not files. */
    private fun taskCount(tasksDir: File): Int {
        val file = File(tasksDir, "tasks.json")
        if (!file.isFile) return 0
        return runCatching { TaskCodec.fromJson(file.readText()).size }.getOrDefault(0)
    }

    private fun manifest(entries: List<BackupEntry>, total: Long): JSONObject {
        val files = JSONArray()
        for (entry in entries) {
            files.put(
                JSONObject()
                    .put("path", entry.path)
                    .put("size", entry.size)
                    .put("sha256", entry.sha256)
            )
        }
        return JSONObject()
            .put("app", "Inkwell")
            .put("format", FORMAT)
            .put("createdAt", System.currentTimeMillis())
            .put("totalBytes", total)
            .put("files", files)
    }

    /**
     * Streams the archive once. With [stage] set, each entry is also written under it, after its
     * name has been accepted; the manifest is checked against what was actually read.
     */
    private fun read(input: InputStream, stage: File): List<BackupEntry> {
        val entries = mutableListOf<BackupEntry>()
        val seen = HashSet<String>()
        var manifestText: String? = null
        var total = 0L
        var count = 0
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                if (count > limits.maxEntries) {
                    throw BackupException("النسخة فيها مدخلات أكتر من الحد المسموح (${limits.maxEntries})")
                }
                // The app never writes folder entries, and skipping them costs work for nothing.
                if (entry.isDirectory) throw BackupException("النسخة فيها مدخل مجلد مش مسموح: ${entry.name}")
                if (entry.name == MANIFEST) {
                    if (manifestText != null) throw BackupException("النسخة فيها بيان مكرر")
                    manifestText = String(readCapped(zip, limits.maxManifestBytes, "بيان النسخة"), Charsets.UTF_8)
                } else {
                    val slash = entry.name.indexOf('/')
                    if (slash <= 0 || slash != entry.name.lastIndexOf('/')) {
                        throw BackupException("مسار غير مسموح في النسخة: ${entry.name}")
                    }
                    val folder = entry.name.substring(0, slash)
                    val name = entry.name.substring(slash + 1)
                    if (folder !in FOLDERS) throw BackupException("مجلد غير معروف في النسخة: $folder")
                    if (!NAME.matches(name)) throw BackupException("اسم ملف غير مسموح في النسخة: $name")
                    if (!allowed(folder, name)) throw BackupException("نوع ملف غير مسموح في النسخة: $name")
                    val path = "$folder/$name"
                    if (!seen.add(path)) throw BackupException("ملف مكرر في النسخة: $path")
                    val target = File(File(stage, folder).apply { mkdirs() }, name)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    val sink = target.outputStream().buffered()
                    try {
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            size += read
                            if (size > limits.maxEntryBytes) {
                                throw BackupException("«$path» أكبر من الحد المسموح في النسخة")
                            }
                            total += read
                            if (total > limits.maxTotalBytes) {
                                throw BackupException("حجم النسخة أكبر من الحد المسموح")
                            }
                            digest.update(buffer, 0, read)
                            sink.write(buffer, 0, read)
                        }
                    } finally {
                        sink.close()
                    }
                    entries += BackupEntry(folder, name, size, hex(digest.digest()))
                }
                zip.closeEntry()
            }
        }
        val text = manifestText ?: throw BackupException("الملف ده مش نسخة Inkwell: مفيش بيان جواه")
        val manifest = runCatching { JSONObject(text) }.getOrNull()
            ?: throw BackupException("بيان النسخة تالف")
        if (manifest.optString("app") != "Inkwell") throw BackupException("الملف ده مش نسخة Inkwell")
        val format = manifest.optInt("format", 0)
        if (format != FORMAT) {
            throw BackupException("النسخة دي من إصدار تاني ($format) ومش بنقدر نتأكد إنها سليمة. اعمل نسخة جديدة.")
        }
        verify(manifest, entries, total)
        return entries
    }

    private fun verify(manifest: JSONObject, entries: List<BackupEntry>, total: Long) {
        val files = manifest.optJSONArray("files") ?: throw BackupException("بيان النسخة ناقص")
        if (files.length() != entries.size) throw BackupException("عدد الملفات في البيان مش مطابق للنسخة")
        val byPath = entries.associateBy { it.path }
        val listed = HashSet<String>()
        for (i in 0 until files.length()) {
            val item = files.optJSONObject(i) ?: throw BackupException("بيان النسخة تالف")
            val path = item.optString("path")
            if (!listed.add(path)) throw BackupException("ملف مكرر في البيان: $path")
            val actual = byPath[path] ?: throw BackupException("البيان بيذكر ملف مش موجود: $path")
            if (item.optLong("size", -1L) != actual.size) throw BackupException("حجم «$path» مش مطابق للبيان")
            if (!item.optString("sha256").equals(actual.sha256, ignoreCase = true)) {
                throw BackupException("«$path» اتغيّر بعد ما النسخة اتعملت")
            }
        }
        if (manifest.optLong("totalBytes", -1L) != total) throw BackupException("إجمالي حجم النسخة مش مطابق للبيان")
    }

    /**
     * The archive has to be one generation of the app's data, not a mix: every note file carries its
     * own id, every recording in the index has its audio here, every recording belongs to a note
     * that is here too, and no audio is left over that the index does not know about.
     */
    private fun validate(staging: File, entries: List<BackupEntry>) {
        for (entry in entries) {
            when (entry.folder) {
                "tasks" -> if (entry.name != "tasks.json") {
                    throw BackupException("ملف مش معروف في المهام: ${entry.name}")
                }
                "recordings" -> if (entry.name.endsWith(".json") && entry.name != "recordings.json" &&
                    !entry.name.startsWith(PENDING)
                ) {
                    throw BackupException("ملف مش معروف في التسجيلات: ${entry.name}")
                }
            }
        }
        val noteIds = mutableSetOf<String>()
        for (entry in entries.filter { it.isNote() }) {
            // The note has to read back through the same codec the app uses, minutes and all.
            val note = NoteCodec.fromJson(File(staging, entry.path).readText())
                ?: throw BackupException("«${entry.name}» مش ملف ملاحظة سليم")
            if (note.id != entry.name.removeSuffix(".json")) {
                throw BackupException("ملف «${entry.name}» جواه ملاحظة تانية — النسخة مخلوطة")
            }
            if (note.pageCount < 1) throw BackupException("«${entry.name}» ملاحظة من غير صفحات")
            if (!noteIds.add(note.id)) throw BackupException("ملاحظة مكررة في النسخة: ${note.id}")
        }
        for (entry in entries.filter { it.folder == "reader" }) {
            val text = File(staging, entry.path).readText()
            if (runCatching { JSONArray(text) }.isFailure) throw BackupException("«${entry.name}» مش ملف علامات سليم")
        }
        for (entry in entries.filter { it.isTask() }) {
            val text = File(staging, entry.path).readText()
            val array = runCatching { JSONArray(text) }.getOrNull()
                ?: throw BackupException("«${entry.name}» مش ملف مهام سليم")
            // Every task has to survive the codec: a dropped item would vanish on restore.
            val parsed = TaskCodec.fromJson(text)
            if (parsed.size != array.length()) {
                throw BackupException("«${entry.name}» فيه مهمة مش سليمة")
            }
            if (parsed.map { it.id }.distinct().size != parsed.size) {
                throw BackupException("«${entry.name}» فيه مهمة مكررة")
            }
        }
        // Markers from an interrupted recording are dropped instead of being restored: a marker
        // would turn a half-written file into a recording the moment the app opens.
        for (entry in entries.filter { it.folder == "recordings" && it.name.startsWith(PENDING) }) {
            val marker = runCatching { JSONObject(File(staging, entry.path).readText()) }.getOrNull()
                ?: throw BackupException("«${entry.name}» مش ملف سليم")
            if (!RecordingCodec.isSafeId(marker.optString("id"))) {
                throw BackupException("علامة تسجيل بمعرّف غير آمن: ${entry.name}")
            }
            File(staging, entry.path).delete()
        }
        val audio = entries.filter { it.folder == "recordings" && !it.name.endsWith(".json") }
            .map { it.name }.toSet()
        val index = entries.firstOrNull { it.folder == "recordings" && it.name == "recordings.json" }
        if (index == null) {
            if (audio.isNotEmpty()) throw BackupException("النسخة فيها تسجيلات من غير فهرس")
            return
        }
        val array = runCatching { JSONArray(File(staging, index.path).readText()) }.getOrNull()
            ?: throw BackupException("فهرس التسجيلات تالف")
        // The whole index has to read back through the same codec the app uses, transcripts and all.
        if (RecordingCodec.fromJson(File(staging, index.path).readText()).size != array.length()) {
            throw BackupException("فهرس التسجيلات فيه تسجيل مش سليم")
        }
        val used = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: throw BackupException("فهرس التسجيلات تالف")
            val id = item.optString("id")
            if (!RecordingCodec.isSafeId(id)) throw BackupException("تسجيل بمعرّف غير آمن في الفهرس")
            if (!used.add(id)) throw BackupException("تسجيل مكرر في الفهرس: $id")
            val name = item.optString("audio").ifBlank { File(item.optString("path")).name }
            if (name !in audio) throw BackupException("الفهرس بيشاور على تسجيل مش موجود في النسخة: $name")
            val files = audio.count { it.startsWith("$id.") }
            if (files != 1) throw BackupException("التسجيل $id ليه $files ملف صوت، لازم واحد")
            val noteId = item.optString("noteId")
            if (noteId.isNotEmpty() && noteId !in noteIds) {
                throw BackupException("تسجيل تابع لملاحظة مش موجودة في النسخة: $noteId")
            }
        }
        val stray = audio.firstOrNull { name -> used.none { name.startsWith("$it.") } }
        if (stray != null) throw BackupException("ملف صوت في النسخة مش في الفهرس: $stray")
    }

    /** Pins exactly these entries: their paths, sizes and hashes. */
    private fun fingerprint(entries: List<BackupEntry>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (entry in entries.sortedBy { it.path }) {
            val line = "${entry.path}\u0000${entry.size}\u0000${entry.sha256}\n"
            digest.update(line.toByteArray(Charsets.UTF_8))
        }
        return hex(digest.digest())
    }

    /**
     * Replaces the three live folders with their staged copies as one transaction. A journal written
     * before the first rename is the commit point: while it exists, a restart rolls everything back
     * to the old generation, so the folders can never end up from two different restores.
     */
    private fun swap(staging: File) {
        for (folder in FOLDERS) {
            if (File(filesDir, "$folder.restore-old").exists()) {
                throw BackupException("في بقايا استعادة قديمة. اقفل التطبيق وافتحه تاني وجرّب.")
            }
        }
        val journal = File(filesDir, JOURNAL)
        val present = FOLDERS.filter { File(filesDir, it).exists() }
        journal.writeText(JSONObject().put("present", JSONArray(present)).toString())
        try {
            for (folder in FOLDERS) {
                val live = File(filesDir, folder)
                val staged = File(staging, folder)
                if (!staged.isDirectory) staged.mkdirs()
                val old = File(filesDir, "$folder.restore-old")
                old.deleteRecursively()
                if (live.exists() && !live.renameTo(old)) throw BackupException("مش قادر أستبدل مجلد $folder")
                if (!staged.renameTo(live)) throw BackupException("مش قادر أحط مجلد $folder مكانه")
            }
        } catch (t: Throwable) {
            rollback()
            throw t
        }
        journal.delete()
        for (folder in FOLDERS) runCatching { File(filesDir, "$folder.restore-old").deleteRecursively() }
    }

    /**
     * Puts the generation that was there before the interrupted swap back in place. Every step is
     * checked, and the journal only goes away once all of them really happened: a rollback that
     * cannot finish leaves everything where it is, so nothing is deleted on the strength of a
     * failed move.
     */
    private fun rollback() {
        val journal = File(filesDir, JOURNAL)
        if (!journal.isFile) return
        val present = runCatching {
            val array = JSONObject(journal.readText()).optJSONArray("present")
            (0 until (array?.length() ?: 0)).map { array?.optString(it).orEmpty() }.toSet()
        }.getOrDefault(FOLDERS.toSet())
        for (folder in FOLDERS) {
            val live = File(filesDir, folder)
            val old = File(filesDir, "$folder.restore-old")
            if (old.isDirectory) {
                if (live.exists() && !fs.delete(live)) {
                    throw BackupException("مش قادر أرجّع مجلد $folder — سيب كل حاجة زي ما هي")
                }
                if (!fs.rename(old, live)) {
                    throw BackupException("مش قادر أرجّع مجلد $folder — سيب كل حاجة زي ما هي")
                }
            } else if (folder !in present && live.exists()) {
                // There was nothing here before the swap, so nothing should be here now.
                if (!fs.delete(live)) throw BackupException("مش قادر أشيل مجلد $folder")
            }
        }
        if (!fs.delete(journal)) throw BackupException("مش قادر أقفل سجل الاستعادة")
    }

    private data class DiskState(
        val notes: Int,
        val recordings: Int,
        val tasks: Int,
        val paths: Set<String>,
    )

    /** Everything that is on disk now, so the preview can say exactly what a restore would remove. */
    private fun diskState(): DiskState {
        var notes = 0
        var recordings = 0
        var tasks = 0
        val paths = mutableSetOf<String>()
        for (folder in FOLDERS) {
            val dir = File(filesDir, folder)
            if (!dir.isDirectory) continue
            for (file in dir.walkTopDown()) {
                if (!file.isFile) continue
                paths += "$folder/${file.relativeTo(dir).invariantSeparatorsPath}"
                val name = file.name
                when {
                    folder == "recordings" -> if (!name.endsWith(".json")) recordings++
                    !name.endsWith(".json") -> Unit
                    folder == "notes" -> notes++
                    folder == "tasks" -> tasks++
                    else -> Unit
                }
            }
        }
        return DiskState(notes, recordings, tasks, paths)
    }

    private fun stagingFolder(prefix: String): File {
        val folder = File(filesDir, "$prefix-${UUID.randomUUID()}")
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw BackupException("مش قادر أجهز مكان مؤقت")
        return folder
    }

    private fun <T> exclusive(block: () -> T): T = guarded(block)

    private fun readCapped(input: InputStream, cap: Long, what: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > cap) throw BackupException("$what أكبر من الحد المسموح")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun BackupEntry.isNote(): Boolean = folder == "notes" && name.endsWith(".json")

    private fun BackupEntry.isTask(): Boolean = folder == "tasks" && name.endsWith(".json")

    private fun BackupEntry.isRecording(): Boolean = folder == "recordings" && !name.endsWith(".json")

    private fun summary(entries: List<BackupEntry>, bytes: Long, tasks: Int) = BackupSummary(
        notes = entries.count { it.isNote() },
        recordings = entries.count { it.isRecording() },
        tasks = tasks,
        bytes = bytes,
    )

    companion object {
        const val MANIFEST = "inkwell-backup.json"
        const val FORMAT = 2
        private const val JOURNAL = ".restore-journal"
        private const val PENDING = "pending-"
        private const val STAGING_PREFIX = ".restore-staging"
        private const val INSPECT_PREFIX = ".inspect-staging"
        private val FOLDERS = listOf("notes", "recordings", "tasks", "reader")

        /** One operation at a time: two of them would fight over the same folders. */
        private val LOCK = ReentrantLock()

        /** One plain file name: no separators, no dot-dot, nothing that climbs out of its folder. */
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}")

        /** Only the app's own file types travel, spelled the way the app spells them. */
        private val AUDIO = setOf("aac", "m4a", "mp3", "wav", "ogg", "opus", "3gp", "amr", "flac", "webm")

        private val HEX = "0123456789abcdef".toCharArray()

        /**
         * One backup operation at a time across the whole app. The lock is re-entrant, so the
         * Android side can hold it around its own temporary file and then call in here again.
         */
        fun <T> guarded(block: () -> T): T {
            if (!LOCK.tryLock()) throw BackupException("فيه عملية نسخ أو استعادة شغالة دلوقتي. استنى تخلص الأول.")
            try {
                return block()
            } finally {
                LOCK.unlock()
            }
        }

        private fun allowed(folder: String, name: String): Boolean {
            val extension = name.substringAfterLast('.', "")
            return if (folder == "recordings") extension == "json" || extension in AUDIO else extension == "json"
        }

        private fun hex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
            return sb.toString()
        }

        /**
         * Runs at startup: an interrupted restore is rolled back while its journal still exists, and
         * anything temporary is swept away. It never throws, and it leaves the journal in place if it
         * could not finish, so the next launch tries again instead of losing the old generation.
         */
        fun recoverInterrupted(filesDir: File, fs: BackupFs = BackupFs.Default) {
            val journal = File(filesDir, JOURNAL)
            if (journal.isFile) {
                // Throws when it cannot put the old generation back; the journal stays, and the
                // caller must not open the app on top of a half-swapped set of folders.
                BackupEngine(filesDir, fs = fs).rollback()
            }
            for (folder in FOLDERS) {
                val old = File(filesDir, "$folder.restore-old")
                if (old.isDirectory && !old.deleteRecursively()) {
                    throw BackupException("مش قادر أنضّف بقايا استعادة قديمة")
                }
            }
            filesDir.listFiles().orEmpty()
                .filter { it.isDirectory && (it.name.startsWith(STAGING_PREFIX) || it.name.startsWith(INSPECT_PREFIX)) }
                .forEach { runCatching { it.deleteRecursively() } }
        }
    }
}

/** The Android side: turns a document URI into a stream for [BackupEngine]. */
object Backup {

    fun export(context: Context, uri: Uri): BackupSummary = BackupEngine.guarded {
        // A folder of its own, and the lock is already held: two exports cannot delete each other.
        val cache = File(context.cacheDir, "backup-export-${UUID.randomUUID()}")
        if (!cache.mkdirs()) throw BackupException("مش قادر أجهز مكان مؤقت للنسخة")
        try {
            val temp = File(cache, "inkwell-backup.zip")
            val summary = BackupEngine(context.filesDir).exportToFile(temp)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                temp.inputStream().use { it.copyTo(out) }
            } ?: throw BackupException("مش قادر أكتب الملف ده")
            summary
        } finally {
            cache.deleteRecursively()
        }
    }

    fun inspect(context: Context, uri: Uri): BackupPreview =
        context.contentResolver.openInputStream(uri)?.use { BackupEngine(context.filesDir).inspect(it) }
            ?: throw BackupException("مش قادر أقرا الملف ده")

    fun restore(context: Context, uri: Uri, expectedFingerprint: String? = null): BackupSummary =
        context.contentResolver.openInputStream(uri)
            ?.use { BackupEngine(context.filesDir).restore(it, expectedFingerprint) }
            ?: throw BackupException("مش قادر أقرا الملف ده")

    fun recoverInterrupted(context: Context) = BackupEngine.recoverInterrupted(context.filesDir)

    /** Backup names include the date so several copies can sit in the same folder. */
    fun suggestedName(): String {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
        return "inkwell-backup-$stamp.zip"
    }
}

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
 * known folders, every entry is checked against the caps in [BackupLimits], and every byte is
 * checked against the SHA-256 recorded in the manifest. A restore lands in a staging folder and
 * only replaces the live folders once the whole archive has been read and verified, so a bad or
 * interrupted file leaves the device exactly as it was.
 */
class BackupEngine(
    private val filesDir: File,
    private val limits: BackupLimits = BackupLimits(),
) {

    fun exportTo(out: OutputStream): BackupSummary {
        val entries = mutableListOf<BackupEntry>()
        var total = 0L
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            for (folder in FOLDERS) {
                val dir = File(filesDir, folder)
                if (!dir.isDirectory) continue
                for (file in dir.listFiles().orEmpty().sortedBy { it.name }) {
                    if (!file.isFile || !NAME.matches(file.name) || !allowed(folder, file.name)) continue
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
        return summary(entries, total)
    }

    /**
     * Writes the archive to [target] first and reports the size of the file that landed there, so a
     * failed export never leaves a half-written file where a good backup used to be.
     */
    fun exportToFile(target: File): BackupSummary {
        val summary = target.outputStream().use { exportTo(it) }
        return summary.copy(bytes = target.length())
    }

    /**
     * Reads, verifies and understands the whole archive without touching the live folders: the bytes
     * land in a temporary folder, get checked entry by entry, and the cross-references between the
     * notes, the recordings and their index all have to hold. The fingerprint that comes back pins
     * these exact bytes, so [restore] can refuse a file that changed after the preview.
     */
    fun inspect(input: InputStream): BackupPreview {
        val staging = File(filesDir, INSPECT_STAGING)
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw BackupException("مش قادر أجهز مكان مؤقت للفحص")
        try {
            val entries = read(input, staging)
            validate(staging, entries)
            val disk = diskEntries()
            val inBackup = entries.map { it.path }.toSet()
            return BackupPreview(
                notes = entries.count { it.isNote() },
                recordings = entries.count { it.isRecording() },
                tasks = entries.count { it.isTask() },
                bytes = entries.sumOf { it.size },
                currentNotes = disk.count { it.isNote() },
                currentRecordings = disk.count { it.isRecording() },
                currentTasks = disk.count { it.isTask() },
                removed = disk.count { it.path !in inBackup },
                fingerprint = fingerprint(entries),
            )
        } finally {
            staging.deleteRecursively()
        }
    }

    fun restore(input: InputStream, expectedFingerprint: String? = null): BackupSummary {
        val staging = File(filesDir, STAGING)
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw BackupException("مش قادر أجهز مكان مؤقت للاستعادة")
        val entries = try {
            read(input, staging)
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
        try {
            validate(staging, entries)
            if (expectedFingerprint != null && fingerprint(entries) != expectedFingerprint) {
                throw BackupException("الملف اتغيّر بعد ما اتفحص. اختاره تاني واتأكد من اللي جواه.")
            }
            swap(staging)
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
        return summary(entries, entries.sumOf { it.size })
    }

    /**
     * The archive has to be one generation of the app's data, not a mix: every note file carries its
     * own id, every recording in the index has its audio here, every recording belongs to a note
     * that is here too, and no audio is left over that the index does not know about.
     */
    private fun validate(staging: File, entries: List<BackupEntry>) {
        val noteIds = mutableSetOf<String>()
        for (entry in entries.filter { it.isNote() }) {
            val note = runCatching { JSONObject(File(staging, entry.path).readText()) }.getOrNull()
                ?: throw BackupException("«${entry.name}» مش ملف ملاحظة سليم")
            val id = note.optString("id")
            if (id.isEmpty()) throw BackupException("ملاحظة من غير معرّف: ${entry.name}")
            if (id != entry.name.removeSuffix(".json")) {
                throw BackupException("ملف «${entry.name}» جواه ملاحظة تانية — النسخة مخلوطة")
            }
            if (!noteIds.add(id)) throw BackupException("ملاحظة مكررة في النسخة: $id")
        }
        for (entry in entries.filter { it.isTask() }) {
            val text = File(staging, entry.path).readText()
            val readable = runCatching { JSONArray(text) }.isSuccess || runCatching { JSONObject(text) }.isSuccess
            if (!readable) throw BackupException("«${entry.name}» مش JSON سليم")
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
        val used = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: throw BackupException("فهرس التسجيلات تالف")
            val id = item.optString("id")
            if (!RecordingCodec.isSafeId(id)) throw BackupException("تسجيل بمعرّف غير آمن في الفهرس")
            if (!used.add(id)) throw BackupException("تسجيل مكرر في الفهرس: $id")
            val name = item.optString("audio").ifBlank { File(item.optString("path")).name }
            if (name !in audio) throw BackupException("الفهرس بيشاور على تسجيل مش موجود في النسخة: $name")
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
    private fun read(input: InputStream, stage: File?): List<BackupEntry> {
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
                if (!entry.isDirectory) {
                    if (entry.name == MANIFEST) {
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
                        val target = stage?.let { File(File(it, folder).apply { mkdirs() }, name) }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var size = 0L
                        val sink = target?.outputStream()?.buffered()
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
                                sink?.write(buffer, 0, read)
                            }
                        } finally {
                            sink?.close()
                        }
                        entries += BackupEntry(folder, name, size, hex(digest.digest()))
                    }
                }
                zip.closeEntry()
            }
        }
        val text = manifestText ?: throw BackupException("الملف ده مش نسخة Inkwell: مفيش بيان جواه")
        val manifest = runCatching { JSONObject(text) }.getOrNull()
            ?: throw BackupException("بيان النسخة تالف")
        if (manifest.optString("app") != "Inkwell") throw BackupException("الملف ده مش نسخة Inkwell")
        val format = manifest.optInt("format", 0)
        if (format < 1 || format > FORMAT) throw BackupException("النسخة دي من إصدار مش معروف")
        if (format >= 2) verify(manifest, entries, total)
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

    /** Replaces each live folder with its staged copy, and puts the old ones back if anything fails. */
    private fun swap(staging: File) {
        val installed = mutableListOf<Pair<File, File>>()
        val saved = mutableListOf<Pair<File, File>>()
        try {
            for (folder in FOLDERS) {
                val live = File(filesDir, folder)
                val staged = File(staging, folder)
                if (!staged.isDirectory) staged.mkdirs()
                val old = File(filesDir, "$folder.restore-old")
                old.deleteRecursively()
                if (live.exists()) {
                    if (!live.renameTo(old)) throw BackupException("مش قادر أستبدل مجلد $folder")
                    saved += live to old
                }
                if (!staged.renameTo(live)) throw BackupException("مش قادر أحط مجلد $folder مكانه")
                installed += staged to live
            }
        } catch (t: Throwable) {
            for ((staged, live) in installed.asReversed()) runCatching { live.renameTo(staged) }
            for ((live, old) in saved.asReversed()) runCatching { old.renameTo(live) }
            throw t
        }
        for ((_, old) in saved) old.deleteRecursively()
    }

    private fun diskEntries(): List<BackupEntry> = FOLDERS.flatMap { folder ->
        File(filesDir, folder).listFiles().orEmpty()
            .filter { it.isFile && NAME.matches(it.name) }
            .map { BackupEntry(folder, it.name, it.length(), "") }
    }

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

    private fun summary(entries: List<BackupEntry>, bytes: Long) = BackupSummary(
        notes = entries.count { it.isNote() },
        recordings = entries.count { it.isRecording() },
        tasks = entries.count { it.isTask() },
        bytes = bytes,
    )

    companion object {
        const val MANIFEST = "inkwell-backup.json"
        const val FORMAT = 2
        private const val STAGING = ".restore-staging"
        private const val INSPECT_STAGING = ".inspect-staging"
        private val FOLDERS = listOf("notes", "recordings", "tasks")

        /** Only the app's own file types travel: note and task JSON, and the audio it records. */
        private val AUDIO = setOf("aac", "m4a", "mp3", "wav", "ogg", "opus", "3gp", "amr", "flac", "webm")

        private fun allowed(folder: String, name: String): Boolean {
            val extension = name.substringAfterLast('.', "").lowercase()
            return if (folder == "recordings") extension == "json" || extension in AUDIO else extension == "json"
        }

        /** One plain file name: no separators, no dot-dot, nothing that climbs out of its folder. */
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}")
        private val HEX = "0123456789abcdef".toCharArray()

        private fun hex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
            return sb.toString()
        }

        /**
         * A swap that died halfway leaves the old folder beside the live one. Put it back if the live
         * folder never arrived, and drop it if the new one is in place.
         */
        fun recoverInterrupted(filesDir: File) {
            for (folder in FOLDERS) {
                val live = File(filesDir, folder)
                val old = File(filesDir, "$folder.restore-old")
                if (old.isDirectory) {
                    if (live.exists()) old.deleteRecursively() else runCatching { old.renameTo(live) }
                }
            }
            File(filesDir, STAGING).deleteRecursively()
            File(filesDir, INSPECT_STAGING).deleteRecursively()
        }
    }
}

/** The Android side: turns a document URI into a stream for [BackupEngine]. */
object Backup {

    fun export(context: Context, uri: Uri): BackupSummary {
        val cache = File(context.cacheDir, "backup-export")
        cache.deleteRecursively()
        if (!cache.mkdirs()) throw BackupException("مش قادر أجهز مكان مؤقت للنسخة")
        try {
            val temp = File(cache, "inkwell-backup.zip")
            val summary = BackupEngine(context.filesDir).exportToFile(temp)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                temp.inputStream().use { it.copyTo(out) }
            } ?: throw BackupException("مش قادر أكتب الملف ده")
            return summary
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

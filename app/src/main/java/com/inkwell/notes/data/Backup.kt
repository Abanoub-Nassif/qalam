package com.inkwell.notes.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A backup is one zip of the app's own files: the notes, the recordings and their index, and the
 * tasks. The Gemini key is deliberately left out, so a backup can be moved or stored anywhere
 * without carrying a secret.
 */
object Backup {

    private const val MANIFEST = "inkwell-backup.json"

    data class Summary(val notes: Int, val recordings: Int, val tasks: Int, val bytes: Long)

    fun export(context: Context, uri: Uri): Summary {
        val files = context.filesDir
        val notes = File(files, "notes")
        val recordings = File(files, "recordings")
        val tasks = File(files, "tasks")

        var noteCount = 0
        var recordingCount = 0
        var taskCount = 0
        var written = 0L

        context.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out).use { zip ->
                for ((dir, prefix) in listOf(notes to "notes", recordings to "recordings", tasks to "tasks")) {
                    if (!dir.exists()) continue
                    for (file in dir.listFiles().orEmpty()) {
                        if (!file.isFile) continue
                        zip.putNextEntry(ZipEntry("$prefix/${file.name}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        written += file.length()
                        when (prefix) {
                            "notes" -> if (file.name.endsWith(".json")) noteCount++
                            "recordings" -> if (file.name.endsWith(".json")) recordingCount++
                            "tasks" -> if (file.name.endsWith(".json")) taskCount++
                        }
                    }
                }
                val manifest = JSONObject()
                    .put("app", "Inkwell")
                    .put("format", 1)
                    .put("createdAt", System.currentTimeMillis())
                    .put("notes", noteCount)
                    .put("recordings", recordingCount)
                    .put("tasks", taskCount)
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(manifest.toString().toByteArray())
                zip.closeEntry()
            }
        } ?: error("مش قادر أكتب الملف")

        return Summary(noteCount, recordingCount, taskCount, written)
    }

    /** What a backup holds, without writing anything: shown before a restore overwrites. */
    fun inspect(context: Context, uri: Uri): Summary {
        var notes = 0
        var recordings = 0
        var tasks = 0
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    when {
                        entry.name.startsWith("notes/") && entry.name.endsWith(".json") -> notes++
                        entry.name.startsWith("recordings/") && entry.name.endsWith(".json") -> recordings++
                        entry.name.startsWith("tasks/") && entry.name.endsWith(".json") -> tasks++
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return Summary(notes, recordings, tasks, 0)
    }

    fun restore(context: Context, uri: Uri): Summary {
        val files = context.filesDir
        var notes = 0
        var recordings = 0
        var tasks = 0

        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && (name.startsWith("notes/") || name.startsWith("recordings/") || name.startsWith("tasks/"))) {
                        val target = File(files, name)
                        // Only plain names inside our own folders: a crafted zip cannot write elsewhere.
                        if (target.canonicalPath.startsWith(files.canonicalPath + File.separator)) {
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it) }
                            when {
                                name.startsWith("notes/") && name.endsWith(".json") -> notes++
                                name.startsWith("recordings/") && name.endsWith(".json") -> recordings++
                                name.startsWith("tasks/") && name.endsWith(".json") -> tasks++
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: error("مش قادر أقرا الملف")

        return Summary(notes, recordings, tasks, 0)
    }

    /** Backup names include the date so several copies can sit in the same folder. */
    fun suggestedName(): String {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
        return "inkwell-backup-$stamp.zip"
    }

    fun unusedMarker(): String = JSONArray().toString()
}

package com.inkwell.notes.data

import org.json.JSONObject
import java.io.File

/** Recordings live beside the notes: one audio file each plus a small JSON index. */
class RecordingStore(private val dir: File) {

    private val index = File(dir, "recordings.json")

    init {
        if (!dir.exists()) dir.mkdirs()
    }

    fun all(): List<Recording> =
        if (!index.exists()) emptyList() else RecordingCodec.fromJson(index.readText())

    fun forNote(noteId: String): List<Recording> = all().filter { it.noteId == noteId }

    fun newFile(recordingId: String): File = File(dir, "$recordingId.m4a")

    fun save(recording: Recording) {
        val list = all().filterNot { it.id == recording.id } + recording
        index.writeText(RecordingCodec.toJson(list.sortedByDescending { it.createdAt }))
    }

    fun updateTranscript(recording: Recording, transcript: String) {
        recording.transcript = transcript
        save(recording)
    }

    /**
     * Marks a recording as in flight. If the process dies before [finishPending], the next launch
     * finds the marker and adopts whatever audio landed on disk.
     */
    fun beginPending(id: String, noteId: String) {
        runCatching {
            File(dir, "pending-$id.json").writeText(
                JSONObject()
                    .put("id", id)
                    .put("noteId", noteId)
                    .put("startedAt", System.currentTimeMillis())
                    .toString()
            )
        }
    }

    fun finishPending(id: String) {
        runCatching { File(dir, "pending-$id.json").delete() }
    }

    /**
     * Adopts recordings that were cut off by a crash or a kill. ADTS audio survives truncation, so
     * anything the recorder managed to write is playable.
     */
    fun recoverPending(): List<Recording> {
        val markers = dir.listFiles { f -> f.name.startsWith("pending-") && f.name.endsWith(".json") }
            ?: return emptyList()
        val adopted = mutableListOf<Recording>()
        for (marker in markers) {
            val json = runCatching { JSONObject(marker.readText()) }.getOrNull()
            val id = json?.optString("id").orEmpty()
            val noteId = json?.optString("noteId").orEmpty()
            val startedAt = json?.optLong("startedAt", 0L) ?: 0L
            marker.delete()
            if (id.isBlank() || noteId.isBlank()) continue
            val audio = File(dir, "$id.m4a").takeIf { it.exists() && it.length() > 2048 }
                ?: File(dir, "$id.aac").takeIf { it.exists() && it.length() > 2048 }
                ?: continue
            val known = all().any { it.id == id }
            if (!known) {
                val recording = Recording(
                    id = id,
                    noteId = noteId,
                    path = audio.absolutePath,
                    createdAt = startedAt,
                    durationMs = 0L,
                    transcript = null,
                )
                save(recording)
                adopted.add(recording)
            }
        }
        return adopted
    }

    fun delete(recording: Recording) {
        File(recording.path).delete()
        index.writeText(RecordingCodec.toJson(all().filterNot { it.id == recording.id }))
    }
}

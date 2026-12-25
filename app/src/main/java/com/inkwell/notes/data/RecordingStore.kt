package com.inkwell.notes.data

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

    fun delete(recording: Recording) {
        File(recording.path).delete()
        index.writeText(RecordingCodec.toJson(all().filterNot { it.id == recording.id }))
    }
}

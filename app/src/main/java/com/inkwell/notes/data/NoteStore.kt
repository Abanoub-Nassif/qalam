package com.inkwell.notes.data

import java.io.File

/** Notes live as one small JSON file each, in the app's private storage. */
class NoteStore(private val dir: File) {

    init {
        if (!dir.exists()) dir.mkdirs()
    }

    fun loadAll(): List<Note> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching { NoteCodec.fromJson(file.readText()) }.getOrNull()
        }.sortedByDescending { it.updatedAt }
    }

    fun save(note: Note) {
        File(dir, note.id + ".json").writeText(NoteCodec.toJson(note))
    }

    fun delete(note: Note) {
        File(dir, note.id + ".json").delete()
    }
}

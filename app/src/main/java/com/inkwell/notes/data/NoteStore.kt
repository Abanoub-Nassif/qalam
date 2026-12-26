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
        // Write beside the real file and swap it in, so an interrupted save cannot truncate a note.
        val target = File(dir, note.id + ".json")
        val temp = File(dir, note.id + ".json.tmp")
        temp.writeText(NoteCodec.toJson(note))
        if (!temp.renameTo(target)) {
            target.writeText(temp.readText())
            temp.delete()
        }
    }

    fun delete(note: Note) {
        File(dir, note.id + ".json").delete()
    }
}

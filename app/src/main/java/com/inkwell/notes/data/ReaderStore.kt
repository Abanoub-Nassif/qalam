package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A place in a book the user wants to come back to, with whatever they wanted to remember. */
data class Bookmark(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "",
    var kind: String = "pdf",
    var page: Int = 0,
    var note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Bookmarks and margin notes for whatever the reading screen has open. */
class ReaderStore(private val dir: File) {

    private val file = File(dir, "bookmarks.json")

    init {
        if (!dir.exists()) dir.mkdirs()
    }

    fun all(): List<Bookmark> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            if (id.isBlank()) return@mapNotNull null
            Bookmark(
                id = id,
                title = o.optString("title"),
                kind = o.optString("kind", "pdf"),
                page = o.optInt("page", 0),
                note = o.optString("note"),
                createdAt = o.optLong("createdAt", 0L),
            )
        }
    }.getOrDefault(emptyList())

    fun add(bookmark: Bookmark) {
        val next = all().filterNot { it.id == bookmark.id } + bookmark
        write(next)
    }

    fun delete(id: String) = write(all().filterNot { it.id == id })

    fun forBook(title: String): List<Bookmark> = all().filter { it.title == title }

    private fun write(list: List<Bookmark>) {
        val array = JSONArray()
        for (b in list.sortedByDescending { it.createdAt }) {
            array.put(
                JSONObject()
                    .put("id", b.id)
                    .put("title", b.title)
                    .put("kind", b.kind)
                    .put("page", b.page)
                    .put("note", b.note)
                    .put("createdAt", b.createdAt)
            )
        }
        // Same rule as the tasks: swap the file in, never leave a half-written one behind.
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(array.toString())
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}

package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject

data class TaskItem(
    val id: String,
    var title: String,
    var dueAt: Long = 0L,
    var done: Boolean = false,
    var focus: Boolean = false,
    var noteId: String = "",
    var timestamp: String = "",
)

object TaskCodec {

    fun toJson(list: List<TaskItem>): String {
        val arr = JSONArray()
        for (t in list) {
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("dueAt", t.dueAt)
                    .put("done", t.done)
                    .put("focus", t.focus)
                    .put("noteId", t.noteId)
                    .put("timestamp", t.timestamp)
            )
        }
        return arr.toString()
    }

    fun fromJson(text: String): List<TaskItem> = runCatching {
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            TaskItem(
                id = o.getString("id"),
                title = o.optString("title", ""),
                dueAt = o.optLong("dueAt", 0L),
                done = o.optBoolean("done", false),
                focus = o.optBoolean("focus", false),
                noteId = o.optString("noteId", ""),
                timestamp = o.optString("timestamp", ""),
            )
        }
    }.getOrDefault(emptyList())
}

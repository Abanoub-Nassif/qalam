package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject

data class Recording(
    val id: String,
    val noteId: String,
    val path: String,
    val createdAt: Long,
    val durationMs: Long,
    var transcript: String? = null,
)

object RecordingCodec {

    fun toJson(list: List<Recording>): String {
        val arr = JSONArray()
        for (r in list) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("noteId", r.noteId)
            o.put("path", r.path)
            o.put("createdAt", r.createdAt)
            o.put("durationMs", r.durationMs)
            r.transcript?.let { o.put("transcript", it) }
            arr.put(o)
        }
        return arr.toString()
    }

    fun fromJson(text: String): List<Recording> = runCatching {
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Recording(
                id = o.getString("id"),
                noteId = o.getString("noteId"),
                path = o.getString("path"),
                createdAt = o.optLong("createdAt", 0L),
                durationMs = o.optLong("durationMs", 0L),
                transcript = if (o.has("transcript")) o.getString("transcript") else null,
            )
        }
    }.getOrDefault(emptyList())
}

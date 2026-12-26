package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * [path] is where the audio sits on this device. It is never written to the index: only the file
 * name is stored, and [RecordingStore] rebuilds the full path from its own folder, so a backup
 * restored on another phone still plays.
 */
data class Recording(
    val id: String,
    val noteId: String,
    val path: String,
    val createdAt: Long,
    val durationMs: Long,
    var transcript: String? = null,
    /** The same words, each with the moment it was said. */
    var lines: List<TranscriptLine> = emptyList(),
)

object RecordingCodec {

    private val SAFE_ID = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")
    private val SAFE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}")

    fun isSafeId(id: String): Boolean = SAFE_ID.matches(id)

    /** The audio file that belongs to [id], by name only. */
    fun audioName(id: String): String = "$id.aac"

    fun toJson(list: List<Recording>): String {
        val arr = JSONArray()
        for (r in list) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("noteId", r.noteId)
            // Only the bare file name travels: an absolute path would point at the old device.
            val name = File(r.path).name
            o.put("audio", if (SAFE_NAME.matches(name)) name else audioName(r.id))
            o.put("createdAt", r.createdAt)
            o.put("durationMs", r.durationMs)
            r.transcript?.let { o.put("transcript", it) }
            if (r.lines.isNotEmpty()) {
                val linesArr = JSONArray()
                for (line in r.lines) {
                    linesArr.put(org.json.JSONObject().put("t", line.timeMs).put("s", line.text))
                }
                o.put("lines", linesArr)
            }
            arr.put(o)
        }
        return arr.toString()
    }

    fun fromJson(text: String): List<Recording> = runCatching {
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            if (!isSafeId(id)) return@mapNotNull null
            val stored = o.optString("audio").ifBlank { File(o.optString("path")).name }
            val audio = if (SAFE_NAME.matches(stored) && stored.startsWith(id)) stored else audioName(id)
            Recording(
                id = id,
                noteId = o.optString("noteId"),
                path = audio,
                createdAt = o.optLong("createdAt", 0L),
                durationMs = o.optLong("durationMs", 0L),
                transcript = if (o.has("transcript")) o.getString("transcript") else null,
                lines = o.optJSONArray("lines")?.let { arr ->
                    (0 until arr.length()).mapNotNull { index ->
                        val line = arr.optJSONObject(index) ?: return@mapNotNull null
                        TranscriptLine(line.optLong("t", 0L), line.optString("s"))
                    }
                }.orEmpty(),
            )
        }
    }.getOrDefault(emptyList())
}

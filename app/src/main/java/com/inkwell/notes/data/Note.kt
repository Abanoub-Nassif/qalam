package com.inkwell.notes.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import org.json.JSONArray
import org.json.JSONObject

data class Note(
    val id: String,
    var title: String,
    var updatedAt: Long,
    val strokes: MutableList<InkStroke> = mutableListOf(),
)

object NoteCodec {

    fun toJson(note: Note): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("id", note.id)
        root.put("title", note.title)
        root.put("updatedAt", note.updatedAt)
        val arr = JSONArray()
        for (stroke in note.strokes) {
            val s = JSONObject()
            s.put("tool", stroke.tool.name)
            s.put("color", stroke.color.toArgb())
            val pts = JSONArray()
            for (p in stroke.points) {
                pts.put(p.x.toDouble())
                pts.put(p.y.toDouble())
                pts.put(p.w.toDouble())
            }
            s.put("pts", pts)
            arr.put(s)
        }
        root.put("strokes", arr)
        return root.toString()
    }

    fun fromJson(text: String): Note? = runCatching {
        val root = JSONObject(text)
        val note = Note(
            id = root.getString("id"),
            title = root.optString("title", "ملاحظة"),
            updatedAt = root.optLong("updatedAt", 0L),
        )
        val arr = root.optJSONArray("strokes") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val tool = runCatching { InkTool.valueOf(s.getString("tool")) }.getOrDefault(InkTool.PEN)
            val stroke = InkStroke(tool, Color(s.optInt("color", 0xFF14140F.toInt())))
            val pts = s.optJSONArray("pts") ?: JSONArray()
            var j = 0
            while (j + 2 < pts.length()) {
                stroke.add(pts.getDouble(j).toFloat(), pts.getDouble(j + 1).toFloat(), pts.getDouble(j + 2).toFloat())
                j += 3
            }
            note.strokes.add(stroke)
        }
        note
    }.getOrNull()
}

package com.inkwell.notes.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.inkwell.notes.ink.InkShape
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class PaperStyle { RULED, GRID, DOTTED, BLANK }

/** An image file name the app wrote itself: no folders, no climbing out. */
private val IMAGES = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}")

enum class NoteMarker { NONE, HEADING, TASK, STAR }

/** A block of typed text sitting on the page, in page pixels. */
data class NoteText(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 24f,
    var y: Float = 24f,
    var text: String = "",
    var sizeSp: Float = 14f,
)

/** A picture on the page. [file] is a name inside the app's images folder, never a full path. */
data class NoteImage(
    val id: String = UUID.randomUUID().toString(),
    var x: Float = 24f,
    var y: Float = 24f,
    var width: Float = 220f,
    var height: Float = 160f,
    var file: String = "",
)

/** One page of a note. A note can hold several. */
class NotePage(
    val id: String = UUID.randomUUID().toString(),
    val strokes: MutableList<InkStroke> = mutableListOf(),
    val texts: MutableList<NoteText> = mutableListOf(),
    val images: MutableList<NoteImage> = mutableListOf(),
    /** What the handwriting on this page was read as, so search can find it. */
    var recognized: String? = null,
)

data class Note(
    val id: String,
    var title: String,
    var updatedAt: Long,
    var folder: String = "",
    var paper: PaperStyle = PaperStyle.RULED,
    var marker: NoteMarker = NoteMarker.NONE,
    var minutes: Minutes? = null,
    var transcript: String? = null,
    val tags: MutableList<String> = mutableListOf(),
    val pages: MutableList<NotePage> = mutableListOf(NotePage()),
) {
    val pageCount: Int get() = pages.size
    fun strokeCount(): Int = pages.sumOf { it.strokes.size }
}

/** One spelling per tag, so "#اجتماع" and "#اجتماع " and "#Meeting" and "#meeting" stay apart only when meant. */
object Tags {

    fun normalize(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").lowercase()

    /** Adds [raw] unless an equivalent tag is already there. Returns whether it was added. */
    fun add(tags: MutableList<String>, raw: String): Boolean {
        val tag = normalize(raw)
        if (tag.isEmpty()) return false
        if (tags.any { normalize(it) == tag }) return false
        tags.add(tag)
        return true
    }

    fun remove(tags: MutableList<String>, tag: String) {
        val target = normalize(tag)
        tags.removeAll { normalize(it) == target }
    }
}

object NoteCodec {

    fun toJson(note: Note): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("id", note.id)
        root.put("title", note.title)
        root.put("updatedAt", note.updatedAt)
        root.put("folder", note.folder)
        root.put("paper", note.paper.name)
        root.put("marker", note.marker.name)
        note.transcript?.let { root.put("transcript", it) }
        if (note.tags.isNotEmpty()) {
            val tagsArr = org.json.JSONArray()
            note.tags.forEach { tagsArr.put(Tags.normalize(it)) }
            root.put("tags", tagsArr)
        }
        note.minutes?.let { root.put("minutes", MinutesCodec.toJson(it)) }
        val pagesArr = JSONArray()
        for (page in note.pages) {
            val p = JSONObject()
            p.put("id", page.id)
            val strokesArr = JSONArray()
            for (stroke in page.strokes) {
                val s = JSONObject()
                s.put("tool", stroke.tool.name)
                s.put("color", stroke.color.toArgb())
                val pts = JSONArray()
                for (pt in stroke.points) {
                    pts.put(pt.x.toDouble())
                    pts.put(pt.y.toDouble())
                    pts.put(pt.w.toDouble())
                }
                s.put("pts", pts)
                stroke.shape?.let { s.put("shape", it.name) }
                if (stroke.dx != 0f || stroke.dy != 0f) {
                    s.put("dx", stroke.dx.toDouble())
                    s.put("dy", stroke.dy.toDouble())
                }
                strokesArr.put(s)
            }
            p.put("strokes", strokesArr)
            page.recognized?.let { p.put("recognized", it) }
            if (page.texts.isNotEmpty()) {
                val textsArr = JSONArray()
                for (t in page.texts) {
                    textsArr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("x", t.x.toDouble())
                            .put("y", t.y.toDouble())
                            .put("text", t.text)
                            .put("sizeSp", t.sizeSp.toDouble())
                    )
                }
                p.put("texts", textsArr)
            }
            if (page.images.isNotEmpty()) {
                val imagesArr = JSONArray()
                for (i in page.images) {
                    imagesArr.put(
                        JSONObject()
                            .put("id", i.id)
                            .put("x", i.x.toDouble())
                            .put("y", i.y.toDouble())
                            .put("width", i.width.toDouble())
                            .put("height", i.height.toDouble())
                            .put("file", i.file)
                    )
                }
                p.put("images", imagesArr)
            }
            pagesArr.put(p)
        }
        root.put("pages", pagesArr)
        return root.toString()
    }

    fun fromJson(text: String): Note? = runCatching {
        val root = JSONObject(text)
        val note = Note(
            id = root.getString("id"),
            title = root.optString("title", "ملاحظة"),
            updatedAt = root.optLong("updatedAt", 0L),
            folder = root.optString("folder", ""),
            paper = runCatching { PaperStyle.valueOf(root.optString("paper", "RULED")) }.getOrDefault(PaperStyle.RULED),
            marker = runCatching { NoteMarker.valueOf(root.optString("marker", "NONE")) }.getOrDefault(NoteMarker.NONE),
            transcript = if (root.has("transcript")) root.getString("transcript") else null,
            minutes = if (root.has("minutes")) MinutesCodec.fromJson(root.getJSONObject("minutes")) else null,
        )
        root.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) Tags.add(note.tags, arr.optString(i))
        }
        note.pages.clear()
        // version 2+: pages; version 1: a flat "strokes" array, which becomes page one.
        val pagesArr = root.optJSONArray("pages")
        if (pagesArr != null) {
            for (i in 0 until pagesArr.length()) {
                val p = pagesArr.getJSONObject(i)
                val page = NotePage(p.optString("id", UUID.randomUUID().toString()), readStrokes(p.optJSONArray("strokes")))
                page.recognized = p.optString("recognized").takeIf { it.isNotBlank() }
                p.optJSONArray("texts")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        page.texts.add(
                            NoteText(
                                id = o.optString("id", UUID.randomUUID().toString()),
                                x = o.optDouble("x", 24.0).toFloat(),
                                y = o.optDouble("y", 24.0).toFloat(),
                                text = o.optString("text"),
                                sizeSp = o.optDouble("sizeSp", 14.0).toFloat(),
                            )
                        )
                    }
                }
                p.optJSONArray("images")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val file = o.optString("file")
                        if (!IMAGES.matches(file)) continue
                        page.images.add(
                            NoteImage(
                                id = o.optString("id", UUID.randomUUID().toString()),
                                x = o.optDouble("x", 24.0).toFloat(),
                                y = o.optDouble("y", 24.0).toFloat(),
                                width = o.optDouble("width", 220.0).toFloat(),
                                height = o.optDouble("height", 160.0).toFloat(),
                                file = file,
                            )
                        )
                    }
                }
                note.pages.add(page)
            }
        } else {
            note.pages.add(NotePage(strokes = readStrokes(root.optJSONArray("strokes"))))
        }
        if (note.pages.isEmpty()) note.pages.add(NotePage())
        note
    }.getOrNull()

    private fun readStrokes(arr: JSONArray?): MutableList<InkStroke> {
        val out = mutableListOf<InkStroke>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val tool = runCatching { InkTool.valueOf(s.getString("tool")) }.getOrDefault(InkTool.PEN)
            val stroke = InkStroke(
                tool,
                Color(s.optInt("color", 0xFF14140F.toInt())),
                dx = s.optDouble("dx", 0.0).toFloat(),
                dy = s.optDouble("dy", 0.0).toFloat(),
                shape = s.optString("shape").takeIf { it.isNotEmpty() }
                    ?.let { name -> runCatching { InkShape.valueOf(name) }.getOrNull() },
            )
            val pts = s.optJSONArray("pts") ?: JSONArray()
            var j = 0
            while (j + 2 < pts.length()) {
                stroke.add(pts.getDouble(j).toFloat(), pts.getDouble(j + 1).toFloat(), pts.getDouble(j + 2).toFloat())
                j += 3
            }
            out.add(stroke)
        }
        return out
    }
}

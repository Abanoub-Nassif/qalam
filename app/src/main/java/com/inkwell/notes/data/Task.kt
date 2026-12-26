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
    /** NONE, DAILY, WEEKLY or MONTHLY. */
    var repeat: String = Repeat.NONE,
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
                    .put("repeat", t.repeat)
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
                repeat = o.optString("repeat", Repeat.NONE),
            )
        }
    }.getOrDefault(emptyList())
}

/** How a task comes back around, and when its next turn is. */
object Repeat {

    const val NONE = "NONE"
    val KINDS = listOf(NONE, "DAILY", "WEEKLY", "MONTHLY")

    fun label(kind: String): String = when (kind) {
        "DAILY" -> "يومي"
        "WEEKLY" -> "أسبوعي"
        "MONTHLY" -> "شهري"
        else -> "بدون تكرار"
    }

    fun cycle(kind: String): String {
        val index = KINDS.indexOf(kind).coerceAtLeast(0)
        return KINDS[(index + 1) % KINDS.size]
    }

    /** The next turn after [dueAt], measured from the task's own time so a late tick does not drift. */
    fun next(kind: String, dueAt: Long): Long {
        if (kind == NONE) return dueAt
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = if (dueAt > 0L) dueAt else System.currentTimeMillis()
        when (kind) {
            "DAILY" -> cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            "WEEKLY" -> cal.add(java.util.Calendar.WEEK_OF_YEAR, 1)
            "MONTHLY" -> cal.add(java.util.Calendar.MONTH, 1)
        }
        return cal.timeInMillis
    }
}

package com.inkwell.notes.data

import org.json.JSONArray
import org.json.JSONObject

data class ActionItem(
    val text: String,
    val owner: String = "",
    val timestamp: String = "",
)

data class Minutes(
    val summary: String,
    val decisions: List<String> = emptyList(),
    val actions: List<ActionItem> = emptyList(),
    val attendees: List<String> = emptyList(),
)

object MinutesCodec {

    fun toJson(m: Minutes): JSONObject {
        val o = JSONObject()
        o.put("summary", m.summary)
        o.put("decisions", JSONArray(m.decisions))
        val actions = JSONArray()
        for (a in m.actions) {
            actions.put(JSONObject().put("text", a.text).put("owner", a.owner).put("timestamp", a.timestamp))
        }
        o.put("actions", actions)
        o.put("attendees", JSONArray(m.attendees))
        return o
    }

    fun fromJson(o: JSONObject): Minutes {
        val decisions = mutableListOf<String>()
        o.optJSONArray("decisions")?.let { arr -> for (i in 0 until arr.length()) decisions.add(arr.optString(i)) }
        val actions = mutableListOf<ActionItem>()
        o.optJSONArray("actions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                actions.add(ActionItem(a.optString("text"), a.optString("owner"), a.optString("timestamp")))
            }
        }
        val attendees = mutableListOf<String>()
        o.optJSONArray("attendees")?.let { arr -> for (i in 0 until arr.length()) attendees.add(arr.optString(i)) }
        return Minutes(
            summary = o.optString("summary", ""),
            decisions = decisions,
            actions = actions,
            attendees = attendees,
        )
    }
}

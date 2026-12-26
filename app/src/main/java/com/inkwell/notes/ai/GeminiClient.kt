package com.inkwell.notes.ai

import android.util.Base64
import com.inkwell.notes.data.ActionItem
import com.inkwell.notes.data.Minutes
import com.inkwell.notes.data.Settings
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gemini over plain REST. No SDK, no key in the repo: the key is read from Settings on the device.
 */
private fun mimeFor(name: String): String = when {
    name.endsWith(".aac", true) -> "audio/aac"
    name.endsWith(".wav", true) -> "audio/wav"
    name.endsWith(".mp3", true) -> "audio/mp3"
    name.endsWith(".ogg", true) -> "audio/ogg"
    else -> "audio/mp4"
}

class GeminiClient(private val settings: Settings) {

    class Failure(message: String) : Exception(message)

    fun configured(): Boolean = settings.geminiKey.isNotBlank()

    suspend fun transcribe(audio: File): String {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        if (!audio.exists()) throw Failure("ملف التسجيل مش موجود.")
        val parts = withContext(Dispatchers.IO) { splitForUpload(audio) }
        if (parts.isEmpty()) throw Failure("ملف التسجيل فاضي.")
        val pieces = mutableListOf<String>()
        for (part in parts) {
            val b64 = Base64.encodeToString(part, Base64.NO_WRAP)
            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().apply {
                    put(JSONObject().put("text", TRANSCRIBE_PROMPT))
                    put(JSONObject().put("inline_data", JSONObject().put("mime_type", mimeFor(audio.name)).put("data", b64)))
                })))
                put("generationConfig", JSONObject().put("temperature", 0.1))
            }
            pieces += call(body).trim()
        }
        return pieces.filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /**
     * Cuts the audio into pieces small enough to send inline. ADTS frames stand on their own, so a
     * cut on a frame boundary gives Gemini a playable piece; we scan forward for the next sync word
     * instead of splitting blindly.
     */
    private fun splitForUpload(audio: File): List<ByteArray> {
        val length = audio.length()
        if (length <= MAX_INLINE) return listOf(audio.readBytes())
        val all = audio.readBytes()
        val pieces = mutableListOf<ByteArray>()
        var start = 0
        while (start < all.size) {
            var end = minOf(start + MAX_INLINE.toInt(), all.size)
            if (end < all.size) {
                // Walk back to the last ADTS sync word so no frame is cut in half.
                var probe = end
                val floor = maxOf(start, end - 8192)
                while (probe > floor) {
                    val sync = probe + 1 < all.size &&
                        (all[probe].toInt() and 0xFF) == 0xFF &&
                        (all[probe + 1].toInt() and 0xF0) == 0xF0
                    if (sync) break
                    probe--
                }
                if (probe > floor) end = probe
            }
            pieces += all.copyOfRange(start, end)
            start = end
        }
        return pieces
    }

    suspend fun minutes(transcript: String): Minutes {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        val prompt = MINUTES_PROMPT + "\n\nالنص:\n" + transcript.take(60000)
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            put("generationConfig", JSONObject().put("temperature", 0.2))
        }
        return parseMinutes(call(body))
    }

    suspend fun ask(question: String, context: String): String {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        val prompt = "جاوب بالعامية المصرية وباختصار اعتمادًا على الملاحظة دي فقط:\n\n$context\n\nالسؤال: $question"
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        }
        return call(body)
    }

    suspend fun tidy(text: String): String {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        val prompt = "حوّل الكلام ده لنقط منظمة قصيرة بنفس اللغة:\n\n$text"
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        }
        return call(body)
    }

    suspend fun translate(text: String, target: String): String {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        val prompt = "ترجم النص ده إلى $target مع الحفاظ على المعنى:\n\n$text"
        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        }
        return call(body)
    }

    private suspend fun call(body: JSONObject): String = withContext(Dispatchers.IO) {
        val model = settings.geminiModel.ifBlank { Settings.DEFAULT_MODEL }
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            // The key travels in a header: URLs end up in logs and crash reports.
            setRequestProperty("x-goog-api-key", settings.geminiKey)
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 120000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw Failure("Gemini رجّع خطأ $code: " + text.take(200))
            extractText(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: throw Failure("رد غير متوقع من Gemini")
        val first = candidates.optJSONObject(0) ?: throw Failure("رد فاضي من Gemini")
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: throw Failure("رد فاضي من Gemini")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text").orEmpty())
        val out = sb.toString().trim()
        if (out.isEmpty()) throw Failure("رد فاضي من Gemini")
        return out
    }

    private fun parseMinutes(raw: String): Minutes {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return Minutes(summary = raw)
        val o = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return Minutes(summary = raw)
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

    companion object {
        // Pieces go up to 6 MiB: base64 adds a third, and a 32-bit phone has to hold both.
        private const val MAX_INLINE = 6L * 1024 * 1024
        private const val TRANSCRIBE_PROMPT =
            "فرّغ التسجيل الصوتي ده بالحرف بنفس اللغة المنطوقة (عربي غالبًا). اكتب النص فقط من غير أي تعليق أو عناوين."
        private val MINUTES_PROMPT = """
            انت بتكتب محضر اجتماع من نص تفريغ. رجّع JSON فقط بالشكل ده:
            {"summary":"...","decisions":["..."],"actions":[{"text":"...","owner":"","timestamp":"00:00"}],"attendees":["..."]}
            الملخص بالعامية المصرية، والقرارات والمهام مختصرة، والتوقيت من نص التفريغ لو موجود.
        """.trimIndent()
    }
}

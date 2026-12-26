package com.inkwell.notes.ai

import android.util.Base64
import com.inkwell.notes.data.ActionItem
import com.inkwell.notes.data.Minutes
import com.inkwell.notes.data.Settings
import com.inkwell.notes.data.Transcript
import com.inkwell.notes.data.TranscriptLine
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

    suspend fun transcribe(audio: File, durationMs: Long = 0L): List<TranscriptLine> {
        if (!configured()) throw Failure("مفتاح Gemini مش متسجل. سجّله من الإعدادات.")
        if (!audio.exists()) throw Failure("ملف التسجيل مش موجود.")
        val ranges = withContext(Dispatchers.IO) { chunkRanges(audio) }
        if (ranges.isEmpty()) throw Failure("ملف التسجيل فاضي.")
        val pieces = mutableListOf<TranscriptLine>()
        val total = audio.length().coerceAtLeast(1L)
        for ((offset, length) in ranges) {
            // One piece in memory at a time: a 32-bit phone cannot hold a whole long recording twice.
            val bytes = withContext(Dispatchers.IO) { readRange(audio, offset, length) }
                ?: throw Failure("مش قادر أقرا التسجيل.")
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().apply {
                    put(JSONObject().put("text", TRANSCRIBE_PROMPT))
                    put(JSONObject().put("inline_data", JSONObject().put("mime_type", mimeFor(audio.name)).put("data", b64)))
                })))
                put("generationConfig", JSONObject().put("temperature", 0.1))
            }
            // Each piece is transcribed on its own, so its stamps are moved to where the piece
            // starts in the recording. The bitrate is constant, so bytes map to time evenly.
            val startMs = if (durationMs > 0) durationMs * offset / total else 0L
            pieces += Transcript.parse(call(body).trim(), startMs)
        }
        return pieces.filter { it.text.isNotBlank() }
    }

    /**
     * Plans the upload: pieces of at most [MAX_INLINE] bytes, each cut on an ADTS frame boundary so
     * no frame is split in half, with a small overlap so a word on a boundary is not lost.
     */
    private fun chunkRanges(audio: File): List<Pair<Long, Int>> {
        val length = audio.length()
        if (length <= 0) return emptyList()
        if (length <= MAX_INLINE) return listOf(0L to length.toInt())
        val ranges = mutableListOf<Pair<Long, Int>>()
        var start = 0L
        while (start < length) {
            var end = minOf(start + MAX_INLINE, length)
            if (end < length) end = alignToFrame(audio, start, end)
            ranges += start to (end - start).toInt()
            if (end >= length) break
            start = maxOf(end - OVERLAP_BYTES, start + 1)
        }
        return ranges
    }

    /** Walks back from [end] to the nearest ADTS sync word, so the piece ends on a frame edge. */
    private fun alignToFrame(audio: File, start: Long, end: Long): Long {
        val window = minOf(8192L, end - start).toInt()
        if (window <= 2) return end
        val buffer = ByteArray(window)
        val read = runCatching {
            java.io.RandomAccessFile(audio, "r").use { raf ->
                raf.seek(end - window)
                raf.readFully(buffer)
            }
        }.getOrNull() ?: return end
        var i = buffer.size - 2
        while (i > 0) {
            val hi = buffer[i].toInt() and 0xFF
            val lo = buffer[i + 1].toInt() and 0xF0
            if (hi == 0xFF && lo == 0xF0) return end - window + i
            i--
        }
        return end
    }

    private fun readRange(audio: File, offset: Long, length: Int): ByteArray? = runCatching {
        java.io.RandomAccessFile(audio, "r").use { raf ->
            raf.seek(offset)
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = raf.read(buffer, read, length - read)
                if (n <= 0) break
                read += n
            }
            if (read == length) buffer else buffer.copyOf(read)
        }
    }.getOrNull()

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
        // The model name goes into the URL path, so only the characters a model name may hold are
        // allowed, and whatever survives is still encoded.
        if (!MODEL_NAME.matches(model)) throw Failure("اسم الموديل مش صالح. اكتبه زي gemini-2.5-flash.")
        val path = java.net.URLEncoder.encode(model, "UTF-8")
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$path:generateContent")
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

        // ~1.4s of audio at 96 kbps, repeated at the start of the next piece.
        private const val OVERLAP_BYTES = 16L * 1024
        private val MODEL_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

        private const val TRANSCRIBE_PROMPT =
            "فرّغ التسجيل الصوتي ده بالحرف بنفس اللغة المنطوقة (عربي غالبًا). " +
                "اكتب كل جملة في سطر، وابدأ كل سطر بالتوقيت بالشكل [mm:ss] من أول الملف. " +
                "من غير أي تعليق أو عناوين أو شرح."
        private val MINUTES_PROMPT = """
            انت بتكتب محضر اجتماع من نص تفريغ. رجّع JSON فقط بالشكل ده:
            {"summary":"...","decisions":["..."],"actions":[{"text":"...","owner":"","timestamp":"00:00"}],"attendees":["..."]}
            الملخص بالعامية المصرية، والقرارات والمهام مختصرة، والتوقيت من نص التفريغ لو موجود.
        """.trimIndent()
    }
}

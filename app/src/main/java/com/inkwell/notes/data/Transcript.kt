package com.inkwell.notes.data

/** One spoken line and the moment in the recording it starts at. */
data class TranscriptLine(val timeMs: Long, val text: String)

/**
 * Turns what the transcriber writes into lines with a time on each. The model is asked for a
 * `[mm:ss]` prefix per line; anything without one keeps the time of the line before it, so a
 * plain paragraph still reads as one block instead of turning into fake timestamps.
 */
object Transcript {

    private val STAMPED = Regex("^\\s*\\[?(?:(\\d{1,2}):(\\d{2}):(\\d{2})|(\\d{1,3}):(\\d{2}))\\]?\\s*(.+)$")

    fun parse(text: String, offsetMs: Long = 0L): List<TranscriptLine> {
        val lines = mutableListOf<TranscriptLine>()
        var lastTime = offsetMs
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val match = STAMPED.matchEntire(line)
            if (match == null) {
                lines.add(TranscriptLine(lastTime, line))
                continue
            }
            val time = if (match.groupValues[1].isNotEmpty()) {
                val h = match.groupValues[1].toLongOrNull() ?: 0L
                val m = match.groupValues[2].toLongOrNull() ?: 0L
                val s = match.groupValues[3].toLongOrNull() ?: 0L
                (h * 3600 + m * 60 + s) * 1000
            } else {
                val m = match.groupValues[4].toLongOrNull() ?: 0L
                val s = match.groupValues[5].toLongOrNull() ?: 0L
                (m * 60 + s) * 1000
            }
            lastTime = offsetMs + time
            val spoken = match.groupValues[6].trim()
            if (spoken.isNotEmpty()) lines.add(TranscriptLine(lastTime, spoken))
        }
        return lines
    }

    fun plain(lines: List<TranscriptLine>): String = lines.joinToString("\n") { it.text }

    /** mm:ss, or h:mm:ss once it passes an hour. */
    fun format(ms: Long): String {
        val total = (ms.coerceAtLeast(0L)) / 1000
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        val two = { n: Long -> n.toString().padStart(2, '0') }
        return if (hours > 0) "$hours:${two(minutes)}:${two(seconds)}" else "${two(minutes)}:${two(seconds)}"
    }
}

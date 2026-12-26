package com.inkwell.notes.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.util.UUID

/**
 * The one owner of the microphone. It lives outside the screen on purpose: recording has to keep
 * going when the screen goes away, so a foreground service drives it instead of a composable.
 *
 * Audio is written as ADTS/AAC, whose frames stand on their own, so a file cut off by a kill is
 * still playable and still transcribes.
 */
object Recorder {

    private var recorder: MediaRecorder? = null
    private var dir: File? = null
    private var noteId: String? = null
    private var id: String? = null
    private var startedAt: Long = 0L

    /** Called on whichever thread stops the recording, so the service can save it too. */
    var onStopped: ((Recording) -> Unit)? = null

    fun isActive(): Boolean = recorder != null

    fun start(context: Context, dir: File, noteId: String): String? {
        if (recorder != null) return id
        val newId = UUID.randomUUID().toString()
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        return try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44100)
            rec.setAudioEncodingBitRate(96000)
            rec.setOutputFile(File(dir, "$newId.aac").absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            this.dir = dir
            this.noteId = noteId
            id = newId
            startedAt = System.currentTimeMillis()
            newId
        } catch (t: Throwable) {
            runCatching { rec.release() }
            null
        }
    }

    fun elapsedMs(): Long = if (recorder == null) 0L else System.currentTimeMillis() - startedAt

    fun amplitude(): Int = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)

    fun stop(): Recording? {
        val rec = recorder ?: return null
        recorder = null
        runCatching { rec.stop() }
        runCatching { rec.release() }
        val currentId = id
        val currentDir = dir
        val currentNote = noteId
        val started = startedAt
        id = null
        dir = null
        noteId = null
        startedAt = 0L
        if (currentId == null || currentDir == null) return null
        val file = File(currentDir, "$currentId.aac")
        if (!file.exists() || file.length() < 1024) return null
        val recording = Recording(
            id = currentId,
            noteId = currentNote.orEmpty(),
            path = file.absolutePath,
            createdAt = started,
            durationMs = if (started > 0) System.currentTimeMillis() - started else 0L,
        )
        onStopped?.invoke(recording)
        return recording
    }
}

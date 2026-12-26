package com.inkwell.notes.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.inkwell.notes.ai.GeminiClient
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.NoteStore
import com.inkwell.notes.data.Reminders
import com.inkwell.notes.data.Recorder
import com.inkwell.notes.data.Bookmark
import com.inkwell.notes.data.ReaderStore
import com.inkwell.notes.data.Repeat
import com.inkwell.notes.data.Recording
import com.inkwell.notes.data.RecordingStore
import com.inkwell.notes.data.Settings
import com.inkwell.notes.data.TaskItem
import com.inkwell.notes.data.TaskStore
import java.io.File

sealed class Screen {
    data object Home : Screen()
    data class Editor(val noteId: String) : Screen()
    data class Recorder(val noteId: String) : Screen()
    data class MinutesView(val noteId: String) : Screen()
    data class Assistant(val noteId: String) : Screen()
    data object Schedule : Screen()
    data object Reading : Screen()
    data object Templates : Screen()
    data object SettingsScreen : Screen()
}

/** One place for the stores and the lists the screens share. */
class AppState(private val context: Context) {

    val settings = Settings(context)
    val gemini = GeminiClient(settings)

    private val noteStore = NoteStore(File(context.filesDir, "notes"))
    private val recordingStore = RecordingStore(File(context.filesDir, "recordings"))
    private val taskStore = TaskStore(File(context.filesDir, "tasks"))
    private val readerStore = ReaderStore(File(context.filesDir, "reader"))

    val notes = mutableStateListOf<Note>()
    val tasks = mutableStateListOf<TaskItem>()
    val recordings = mutableStateListOf<Recording>()
    var bookmarks by mutableStateOf<List<Bookmark>>(emptyList())
        private set

    var screen by mutableStateOf<Screen>(Screen.Home)
    var recoveredCount by mutableStateOf(0)

    /** Holds the action that is waiting for the user to accept what goes to Gemini. */
    var consentRequest by mutableStateOf<(() -> Unit)?>(null)

    fun withConsent(action: () -> Unit) {
        if (settings.geminiConsent) action() else consentRequest = action
    }

    fun grantConsent() {
        settings.geminiConsent = true
        val action = consentRequest
        consentRequest = null
        action?.invoke()
    }

    fun dismissConsent() {
        consentRequest = null
    }
    var query by mutableStateOf("")
    var folder by mutableStateOf("")

    private var started = false

    /**
     * Called once the app is open: with a PIN set, nothing on disk is touched before this, so a
     * locked app holds no notes in memory at all.
     */
    fun start() {
        if (started) return
        started = true
        reload()
    }

    init {
        // Whoever stops the recording - the screen or the notification - it lands in the index.
        Recorder.onStopped = { recording ->
            saveRecording(recording)
            finishRecording(recording.id)
        }
    }

    fun reload() {
        notes.clear()
        notes.addAll(noteStore.loadAll())
        tasks.clear()
        tasks.addAll(taskStore.all())
        runCatching { reloadBookmarks() }
        val recovered = runCatching { recordingStore.recoverPending() }.getOrDefault(emptyList())
        recordings.clear()
        recordings.addAll(recordingStore.all())
        if (recovered.isNotEmpty()) recoveredCount = recovered.size
        runCatching { Reminders.rescheduleAll(context, tasks) }
    }

    fun note(id: String): Note? = notes.firstOrNull { it.id == id }

    fun saveNote(note: Note) {
        note.updatedAt = System.currentTimeMillis()
        noteStore.save(note)
        val index = notes.indexOfFirst { it.id == note.id }
        if (index >= 0) notes[index] = note else notes.add(0, note)
        notes.sortByDescending { it.updatedAt }
    }

    fun newNote(title: String = ""): Note {
        val note = Note(
            id = java.util.UUID.randomUUID().toString(),
            title = title.ifBlank { "ملاحظة " + formatDate(System.currentTimeMillis()).substringBefore(" ·") },
            updatedAt = System.currentTimeMillis(),
            folder = folder,
        )
        saveNote(note)
        return note
    }

    fun deleteNote(note: Note) {
        noteStore.delete(note)
        notes.removeAll { it.id == note.id }
        // Pictures the note placed are its own: they go with it.
        runCatching {
            val dir = java.io.File(context.filesDir, "images")
            note.pages.flatMap { it.images }.forEach { File(dir, it.file).delete() }
        }
        recordings.filter { it.noteId == note.id }.forEach { recordingStore.delete(it) }
        recordings.removeAll { it.noteId == note.id }
        // The audio is gone; the exported PDF/Word copies of the same note should not survive it.
        runCatching {
            val dir = java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "exports")
            val prefix = Export.safeName(note.title)
            dir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
        }
    }

    fun folders(): List<String> = notes.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()

    /** Copies a picture the user picked into the app's own folder and returns its file name. */
    fun saveImage(uri: android.net.Uri): String? {
        val dir = File(context.filesDir, "images").apply { mkdirs() }
        val type = context.contentResolver.getType(uri).orEmpty()
        val extension = when {
            type.endsWith("jpeg") -> "jpg"
            type.endsWith("png") -> "png"
            type.endsWith("webp") -> "webp"
            else -> "img"
        }
        val name = "${java.util.UUID.randomUUID()}.$extension"
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                File(dir, name).outputStream().use { output -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
        return if (copied) name else null
    }

    fun reloadBookmarks() {
        bookmarks = readerStore.all()
    }

    fun addBookmark(bookmark: Bookmark) {
        readerStore.add(bookmark)
        reloadBookmarks()
    }

    fun deleteBookmark(id: String) {
        readerStore.delete(id)
        reloadBookmarks()
    }

    fun beginRecording(id: String, noteId: String) = recordingStore.beginPending(id, noteId)

    fun finishRecording(id: String) = recordingStore.finishPending(id)

    fun saveRecording(recording: Recording) {
        recordingStore.save(recording)
        recordings.removeAll { it.id == recording.id }
        recordings.add(0, recording)
    }

    fun updateRecording(recording: Recording) = saveRecording(recording)

    fun deleteRecording(recording: Recording) {
        recordingStore.delete(recording)
        recordings.removeAll { it.id == recording.id }
    }

    fun recordingsFor(noteId: String): List<Recording> = recordings.filter { it.noteId == noteId }

    fun upsertTask(task: TaskItem) {
        // A task that repeats never piles up copies: ticking it moves it to its next turn.
        val settled = if (task.done && task.repeat != Repeat.NONE) {
            task.done = false
            task.dueAt = Repeat.next(task.repeat, task.dueAt)
            task
        } else {
            task
        }
        tasks.clear()
        tasks.addAll(taskStore.upsert(settled))
        // The alarm follows the task: moved, repeated or ticked, the old one is replaced.
        runCatching { Reminders.schedule(context, settled) }
    }

    fun deleteTask(id: String) {
        tasks.clear()
        tasks.addAll(taskStore.delete(id))
        runCatching { Reminders.cancel(context, id) }
    }
}

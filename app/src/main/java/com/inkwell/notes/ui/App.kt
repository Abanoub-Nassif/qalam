package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.NoteStore
import com.inkwell.notes.ocr.MlKitHandwritingRecognizer
import java.io.File
import java.util.UUID

@Composable
fun InkwellApp() {
    val context = LocalContext.current
    val store = remember { NoteStore(File(context.filesDir, "notes")) }
    val recognizer = remember { MlKitHandwritingRecognizer() }
    var notes by remember { mutableStateOf(store.loadAll()) }
    var openId by remember { mutableStateOf<String?>(null) }
    var recordingFor by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Paper)) {
        val open = notes.firstOrNull { it.id == openId }
        if (open == null) {
            HomeScreen(
                notes = notes,
                onOpen = { openId = it.id },
                onNew = {
                    val note = Note(
                        id = UUID.randomUUID().toString(),
                        title = "ملاحظة " + formatDate(System.currentTimeMillis()).substringBefore(" ·"),
                        updatedAt = System.currentTimeMillis(),
                    )
                    store.save(note)
                    notes = store.loadAll()
                    openId = note.id
                },
                onDelete = { note ->
                    store.delete(note)
                    notes = store.loadAll()
                },
            )
        } else if (recordingFor == open.id) {
            RecordScreen(note = open, onBack = { recordingFor = null })
        } else {
            NoteScreen(
                note = open,
                recognizer = recognizer,
                onChange = { saved ->
                    store.save(saved)
                    notes = store.loadAll()
                },
                onBack = { openId = null },
                onOpenRecording = { recordingFor = open.id },
            )
        }
    }
}

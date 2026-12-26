package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.NoteMarker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(state: AppState) {
    var showFolderDialog by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf("") }

    val visible = state.notes
        .filter { state.folder.isBlank() || it.folder == state.folder }
        .filter { note ->
            val q = state.query.trim()
            q.isBlank() ||
                note.title.contains(q, ignoreCase = true) ||
                note.tags.any { it.contains(q, ignoreCase = true) } ||
                note.transcript?.contains(q, ignoreCase = true) == true ||
                note.folder.contains(q, ignoreCase = true) ||
                // Handwriting the user turned into text with "لنص" is searchable too.
                note.pages.any { page ->
                    page.recognized?.contains(q, ignoreCase = true) == true ||
                        page.texts.any { it.text.contains(q, ignoreCase = true) }
                }
        }

    Column(Modifier.fillMaxSize().background(Paper)) {
        ScreenHeader(
            title = "Inkwell",
            subtitle = "${state.notes.size} ملاحظة · ${state.folders().size} فولدر",
            actions = {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(InkBlack)
                        .clickable { state.screen = Screen.Editor(state.newNote().id) },
                    contentAlignment = Alignment.Center,
                ) { Text("+", fontSize = 22.sp, color = PaperCard) }
            },
        )

        Box(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp)).background(PaperCard).padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { state.query = it },
                placeholder = { Text("دوّر على ملاحظة", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        LazyRow(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Chip("الكل", state.folder.isBlank()) { state.folder = "" } }
            val folders = state.folders()
            items(folders.size) { i ->
                val f = folders[i]
                Chip(f, state.folder == f) { state.folder = f }
            }
            item { ChipIcon("فولدر", "page_add", false) { showFolderDialog = true } }
        }

        if (visible.isEmpty()) {
            EmptyState(if (state.query.isBlank()) "مفيش ملاحظات لسه. اضغط + وابدأ تكتب." else "مفيش نتايج للبحث ده.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(visible, key = { it.id }) { note ->
                    NoteCard(
                        note = note,
                        hasRecording = state.recordingsFor(note.id).isNotEmpty(),
                        onClick = { state.screen = Screen.Editor(note.id) },
                        onDelete = { state.deleteNote(note) },
                    )
                }
            }
        }
    }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    val name = newFolder.trim()
                    if (name.isNotEmpty()) state.folder = name
                    newFolder = ""
                    showFolderDialog = false
                }) { Text("تمام") }
            },
            dismissButton = { TextButton(onClick = { showFolderDialog = false }) { Text("إلغاء") } },
            title = { Text("فولدر جديد") },
            text = {
                OutlinedTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it },
                    singleLine = true,
                    placeholder = { Text("اسم الفولدر") },
                )
            },
        )
    }
}

@Composable
private fun NoteCard(note: Note, hasRecording: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    Box(
        Modifier
            .height(150.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(PaperCard)
            .clickable { onClick() }
            .padding(14.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (note.marker) {
                    NoteMarker.STAR -> InkIcon("star", size = 14.dp, alpha = 0.45f)
                    NoteMarker.TASK -> InkIcon("check", size = 14.dp, alpha = 0.45f)
                    NoteMarker.HEADING -> InkIcon("title", size = 14.dp, alpha = 0.45f)
                    NoteMarker.NONE -> InkIcon("notes", size = 14.dp, alpha = 0.3f)
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    note.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkBlack,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(formatDate(note.updatedAt), fontSize = 11.sp, color = InkBlack.copy(alpha = 0.45f))
            Text(
                "${note.pageCount} صفحة · ${note.strokeCount()} خط",
                fontSize = 11.sp,
                color = InkBlack.copy(alpha = 0.45f),
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasRecording) {
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp)).background(InkBlack.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) { Text("مسجّل", fontSize = 10.sp, color = InkBlack.copy(alpha = 0.6f)) }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "حذف",
                    fontSize = 10.sp,
                    color = InkBlack.copy(alpha = 0.35f),
                    modifier = Modifier.clickable { onDelete() }.padding(4.dp),
                )
            }
        }
    }
}

fun formatDate(millis: Long): String {
    if (millis <= 0L) return ""
    val fmt = SimpleDateFormat("d MMM yyyy · h:mm a", Locale("ar"))
    return fmt.format(Date(millis))
}

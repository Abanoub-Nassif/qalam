package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.TaskItem
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun MinutesScreen(state: AppState, note: Note) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var minutes by remember(note.id) { mutableStateOf(note.minutes) }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("رجوع", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { state.screen = Screen.Editor(note.id) }.padding(6.dp))
            Text(note.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkBlack,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Text(if (busy) "..." else "اعمل محضر", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable(enabled = !busy) {
                    val transcript = note.transcript
                    if (transcript.isNullOrBlank()) {
                        error = "مفيش تفريغ. سجّل وفرّغ الأول من شاشة التسجيل."
                    } else {
                        state.withConsent {
                            busy = true
                            error = null
                            scope.launch {
                                runCatching { state.gemini.minutes(transcript) }
                                    .onSuccess { note.minutes = it; minutes = it; state.saveNote(note) }
                                    .onFailure { error = it.message ?: "فشل" }
                                busy = false
                            }
                        }
                    }
                }.padding(6.dp))
        }

        val m = minutes
        if (m == null) {
            EmptyState(error ?: "لسه مفيش محضر. التفريغ بيبقى جاهز من شاشة التسجيل.")
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    CardBox(Modifier.fillMaxWidth()) {
                        Column {
                            Text("الملخص", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
                            Text(m.summary, fontSize = 14.sp, color = InkBlack)
                        }
                    }
                }
                if (m.decisions.isNotEmpty()) {
                    item { SectionTitle("القرارات") }
                    items(m.decisions) { d ->
                        CardBox(Modifier.fillMaxWidth()) { Text("• $d", fontSize = 13.sp, color = InkBlack) }
                    }
                }
                if (m.actions.isNotEmpty()) {
                    item { SectionTitle("المهام") }
                    items(m.actions) { a ->
                        CardBox(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(a.text, fontSize = 13.sp, color = InkBlack)
                                    val meta = listOf(a.owner, a.timestamp).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (meta.isNotBlank()) Text(meta, fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                                }
                                Box(
                                    Modifier.clip(RoundedCornerShape(10.dp)).background(InkBlack.copy(alpha = 0.08f))
                                        .clickable {
                                            state.upsertTask(
                                                TaskItem(
                                                    id = UUID.randomUUID().toString(),
                                                    title = a.text,
                                                    noteId = note.id,
                                                    timestamp = a.timestamp,
                                                )
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) { Text("للجدول", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.7f)) }
                            }
                        }
                    }
                }
                if (m.attendees.isNotEmpty()) {
                    item { SectionTitle("الحاضرين") }
                    item {
                        CardBox(Modifier.fillMaxWidth()) {
                            Text(m.attendees.joinToString("، "), fontSize = 13.sp, color = InkBlack)
                        }
                    }
                }
                item { VSpace(24.dp) }
            }
        }
    }
}

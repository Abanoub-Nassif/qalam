package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.TaskItem
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun AssistantScreen(state: AppState, note: Note) {
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun context(): String {
        val transcript = note.transcript.orEmpty()
        val actions = note.minutes?.actions?.joinToString("\n") { it.text }.orEmpty()
        return "العنوان: ${note.title}\nعدد الصفحات: ${note.pageCount}\nالتفريغ:\n$transcript\nالمهام:\n$actions"
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("رجوع", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { state.screen = Screen.Editor(note.id) }.padding(6.dp))
            Text("المساعد", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkBlack,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("اسأل عن الملاحظة أو التسجيل", fontSize = 13.sp) },
                modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { PillIcon(if (busy) "..." else "اسأل", "send", enabled = !busy && question.isNotBlank()) {
                    state.withConsent {
                        busy = true
                        scope.launch {
                            answer = runCatching { state.gemini.ask(question, context()) }
                                .getOrElse { it.message ?: "فشل" }
                            busy = false
                        }
                    }
                }
                }
                item { PillIcon("رتّب الكتابة", "highlight", enabled = !busy) {
                    val text = note.transcript
                    if (text.isNullOrBlank()) answer = "مفيش نص مرتبط بالملاحظة لسه."
                    else {
                        state.withConsent {
                            busy = true
                            scope.launch {
                                answer = runCatching { state.gemini.tidy(text) }.getOrElse { it.message ?: "فشل" }
                                busy = false
                            }
                        }
                    }
                }
                }
                item { PillIcon("ترجم للإنجليزي", "sparkle", enabled = !busy) {
                    val text = note.transcript ?: note.title
                    state.withConsent {
                        busy = true
                        scope.launch {
                            answer = runCatching { state.gemini.translate(text, "الإنجليزية") }.getOrElse { it.message ?: "فشل" }
                            busy = false
                        }
                    }
                }
                }
            }
            if (answer.isNotBlank()) {
                CardBox(Modifier.fillMaxWidth()) {
                    Column {
                        Text(answer, fontSize = 13.sp, color = InkBlack)
                        Text(
                            "أضف كمهمة",
                            fontSize = 11.sp,
                            color = InkBlack.copy(alpha = 0.6f),
                            modifier = Modifier.clickable {
                                state.upsertTask(
                                    TaskItem(id = UUID.randomUUID().toString(), title = answer.take(120), noteId = note.id)
                                )
                            }.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

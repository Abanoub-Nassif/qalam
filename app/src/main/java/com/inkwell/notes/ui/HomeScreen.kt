package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    notes: List<Note>,
    onOpen: (Note) -> Unit,
    onNew: () -> Unit,
    onDelete: (Note) -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Paper)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 34.dp, bottom = 12.dp)) {
                Text("Inkwell", fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = InkBlack)
                Text(
                    "دفتر بيكتب بإيدك، زي الورقة",
                    fontSize = 13.sp,
                    color = InkBlack.copy(alpha = 0.55f),
                )
            }
            if (notes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("مفيش ملاحظات لسه. اضغط + وابدأ تكتب.", fontSize = 14.sp, color = InkBlack.copy(alpha = 0.55f))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(notes, key = { it.id }) { note ->
                        NoteRow(note = note, onOpen = { onOpen(note) }, onDelete = { onDelete(note) })
                    }
                    item { Spacer(Modifier.size(96.dp)) }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(22.dp)
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(InkBlack)
                .clickable { onNew() },
            contentAlignment = Alignment.Center,
        ) {
            Text("+", fontSize = 30.sp, color = PaperCard, fontWeight = FontWeight.Light)
        }
    }
}

@Composable
private fun NoteRow(note: Note, onOpen: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PaperCard)
            .clickable { onOpen() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(note.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = InkBlack)
            Text(
                "${formatDate(note.updatedAt)} · ${note.strokes.size} خط",
                fontSize = 12.sp,
                color = InkBlack.copy(alpha = 0.5f),
            )
        }
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).clickable { onDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Text("حذف", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.45f))
        }
    }
}

fun formatDate(millis: Long): String {
    if (millis <= 0L) return ""
    val fmt = SimpleDateFormat("d MMM yyyy · h:mm a", Locale("ar"))
    return fmt.format(Date(millis))
}

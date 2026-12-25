package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import com.inkwell.notes.ink.InkCanvas
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import com.inkwell.notes.ocr.HandwritingRecognizer
import com.inkwell.notes.ocr.RecognitionResult
import kotlinx.coroutines.launch

private val PEN_COLORS = listOf(
    Color(0xFF14140F),
    Color(0xFF5A5A52),
    Color(0xFF9B9B92),
)
private val PEN_WIDTHS = listOf(2.6f, 4.4f, 7f)

@Composable
fun NoteScreen(
    note: Note,
    recognizer: HandwritingRecognizer,
    onChange: (Note) -> Unit,
    onBack: () -> Unit,
    onOpenRecording: () -> Unit,
) {
    val strokes = remember(note.id) { mutableStateListOf<InkStroke>().also { it.addAll(note.strokes) } }
    val redoStack = remember(note.id) { mutableStateListOf<InkStroke>() }
    var tool by remember { mutableStateOf(InkTool.PEN) }
    var color by remember { mutableStateOf(PEN_COLORS[0]) }
    var width by remember { mutableStateOf(PEN_WIDTHS[1]) }
    var message by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var draftTitle by remember(note.id) { mutableStateOf(note.title) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun persist() {
        note.strokes.clear()
        note.strokes.addAll(strokes)
        note.updatedAt = System.currentTimeMillis()
        onChange(note)
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "رجوع",
                fontSize = 14.sp,
                color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { persist(); onBack() }.padding(6.dp),
            )
            Text(
                note.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = InkBlack,
                modifier = Modifier
                    .weight(1f)
                    .clickable { draftTitle = note.title; renaming = true }
                    .padding(horizontal = 12.dp),
            )
            Text(
                "تسجيل",
                fontSize = 13.sp,
                color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { persist(); onOpenRecording() }.padding(6.dp),
            )
            Text(
                if (busy) "..." else "تحويل لكتابة",
                fontSize = 13.sp,
                color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable(enabled = !busy && strokes.isNotEmpty()) {
                    busy = true
                    scope.launch {
                        message = when (val result = recognizer.recognize(strokes.toList())) {
                            is RecognitionResult.Text -> result.value
                            RecognitionResult.Empty -> "مفيش كتابة كفاية"
                            is RecognitionResult.Unavailable -> result.reason
                        }
                        busy = false
                    }
                }.padding(6.dp),
            )
        }

        Toolbar(
            tool = tool,
            color = color,
            width = width,
            canUndo = strokes.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            onTool = { tool = it },
            onColor = { color = it; tool = InkTool.PEN },
            onWidth = { width = it },
            onUndo = {
                val last = strokes.removeLastOrNull()
                if (last != null) { redoStack.add(last); persist() }
            },
            onRedo = {
                val next = redoStack.removeLastOrNull()
                if (next != null) { strokes.add(next); persist() }
            },
            onClear = {
                if (strokes.isNotEmpty()) {
                    redoStack.clear()
                    strokes.clear()
                    persist()
                }
            },
        )

        Box(Modifier.fillMaxSize().drawBehind {
            val step = 34.dp.toPx()
            var y = step
            while (y < size.height) {
                drawLine(InkLine.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
            drawLine(InkLine.copy(alpha = 0.7f), Offset(34.dp.toPx(), 0f), Offset(34.dp.toPx(), size.height), strokeWidth = 1.5f)
        }) {
            InkCanvas(
                strokes = strokes,
                tool = tool,
                color = color,
                baseWidth = width,
                onStrokeDone = { stroke ->
                    strokes.add(stroke)
                    redoStack.clear()
                    persist()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            confirmButton = {
                TextButton(onClick = {
                    val clean = draftTitle.trim()
                    note.title = if (clean.isEmpty()) "ملاحظة" else clean
                    renaming = false
                    persist()
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("إلغاء") } },
            title = { Text("اسم الملاحظة") },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it },
                    singleLine = true,
                )
            },
        )
    }

    val text = message
    if (text != null) {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text("تمام") } },
            title = { Text("اللي اتقرأ") },
            text = { Text(text) },
        )
    }
}

@Composable
private fun Toolbar(
    tool: InkTool,
    color: Color,
    width: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    onTool: (InkTool) -> Unit,
    onColor: (Color) -> Unit,
    onWidth: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Chip("قلم", tool == InkTool.PEN) { onTool(InkTool.PEN) }
        Chip("تظليل", tool == InkTool.HIGHLIGHTER) { onTool(InkTool.HIGHLIGHTER) }
        Chip("ممحاة", tool == InkTool.ERASER) { onTool(InkTool.ERASER) }

        Box(Modifier.width(8.dp))

        for (c in PEN_COLORS) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(c)
                    .clickable { onColor(c) },
            )
        }

        Box(Modifier.width(8.dp))

        for (w in PEN_WIDTHS) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (width == w) InkBlack.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { onWidth(w) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size((w + 3).dp)
                        .clip(RoundedCornerShape(50))
                        .background(InkBlack),
                )
            }
        }

        Box(Modifier.weight(1f))

        Text(
            "تراجع",
            fontSize = 12.sp,
            color = InkBlack.copy(alpha = if (canUndo) 0.6f else 0.25f),
            modifier = Modifier.clickable(enabled = canUndo) { onUndo() }.padding(6.dp),
        )
        Text(
            "إعادة",
            fontSize = 12.sp,
            color = InkBlack.copy(alpha = if (canRedo) 0.6f else 0.25f),
            modifier = Modifier.clickable(enabled = canRedo) { onRedo() }.padding(6.dp),
        )
        Text(
            "مسح",
            fontSize = 12.sp,
            color = InkBlack.copy(alpha = 0.6f),
            modifier = Modifier.clickable { onClear() }.padding(6.dp),
        )
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) InkBlack else InkBlack.copy(alpha = 0.06f))
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) PaperCard else InkBlack.copy(alpha = 0.75f),
        )
    }
}

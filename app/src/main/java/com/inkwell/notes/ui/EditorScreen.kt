package com.inkwell.notes.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.NoteMarker
import com.inkwell.notes.data.NoteImage
import com.inkwell.notes.data.NotePage
import com.inkwell.notes.data.NoteText
import com.inkwell.notes.data.PaperStyle
import com.inkwell.notes.data.Tags
import com.inkwell.notes.ink.InkCanvas
import java.io.File
import kotlin.math.roundToInt
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkShape
import com.inkwell.notes.ink.InkTool
import com.inkwell.notes.ocr.HandwritingRecognizer
import com.inkwell.notes.ocr.MlKitHandwritingRecognizer
import com.inkwell.notes.ocr.RecognitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues

private val PEN_COLORS = listOf(Color(0xFF14140F), Color(0xFF5A5A52), Color(0xFF9B9B92))
private val PEN_WIDTHS = listOf(2.6f, 4.4f, 7f)
private val SHAPE_OPTIONS = listOf("FREE", "LINE", "RECT", "OVAL")
private val SHAPE_LABELS = listOf("حر", "خط", "مستطيل", "دائرة")

@Composable
fun EditorScreen(state: AppState, note: Note) {
    val context = LocalContext.current
    val recognizer: HandwritingRecognizer = remember { MlKitHandwritingRecognizer() }
    val scope = rememberCoroutineScope()

    var pageIndex by rememberSaveable(note.id) { mutableStateOf(0) }
    // A saved index can outlive the page it pointed at.
    androidx.compose.runtime.LaunchedEffect(note.pages.size) {
        if (pageIndex > note.pages.lastIndex) pageIndex = note.pages.lastIndex.coerceAtLeast(0)
    }
    val page: NotePage = note.pages.getOrElse(pageIndex) { note.pages.first() }
    val strokes = remember(note.id, page.id) { mutableStateListOf<InkStroke>().also { it.addAll(page.strokes) } }
    val redo = remember(note.id, page.id) { mutableStateListOf<InkStroke>() }

    // Kept across rotation: the page, the tool and the ink are part of what the user is doing.
    var toolName by rememberSaveable { mutableStateOf(InkTool.PEN.name) }
    val tool = runCatching { InkTool.valueOf(toolName) }.getOrDefault(InkTool.PEN)
    var penOnly by remember { mutableStateOf(state.settings.penOnly) }
    var tagDialog by remember { mutableStateOf(false) }
    var removingTag by remember { mutableStateOf<String?>(null) }
    var selection by remember(note.id, pageIndex) { mutableStateOf<List<InkStroke>>(emptyList()) }
    var draftTag by remember { mutableStateOf("") }
    var shadeIndex by rememberSaveable { mutableStateOf(0) }
    val shade = PEN_COLORS[shadeIndex.coerceIn(0, PEN_COLORS.lastIndex)]
    var widthIndex by rememberSaveable { mutableStateOf(1) }
    var shapeName by rememberSaveable { mutableStateOf("FREE") }
    val shape = if (shapeName == "FREE") null else runCatching { InkShape.valueOf(shapeName) }.getOrNull()
    val width = PEN_WIDTHS[widthIndex.coerceIn(0, PEN_WIDTHS.lastIndex)]
    var renaming by remember { mutableStateOf(false) }
    var draftTitle by remember(note.id) { mutableStateOf(note.title) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var editingText by remember { mutableStateOf<NoteText?>(null) }
    var draftText by remember { mutableStateOf("") }


    fun persist() {
        page.strokes.clear()
        page.strokes.addAll(strokes)
        state.saveNote(note)
    }

    fun recognizePage() {
        if (busy || strokes.isEmpty()) return
        busy = true
        scope.launch {
            message = try {
                when (val r = recognizer.recognize(strokes.toList())) {
                    is RecognitionResult.Text -> {
                        // Saved with the page, so a search for these words finds the note.
                        page.recognized = r.value
                        persist()
                        r.value
                    }
                    RecognitionResult.Empty -> "مفيش كتابة كفاية"
                    is RecognitionResult.Unavailable -> r.reason
                }
            } catch (t: Throwable) {
                t.message ?: "التعرف فشل"
            } finally {
                busy = false
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val saved = state.saveImage(uri)
            if (saved == null) {
                message = "مش قادر أضيف الصورة دي"
            } else {
                page.images.add(NoteImage(x = 24f, y = 24f + page.images.size * 24f, file = saved))
                persist()
                message = "الصورة اتضافت — اسحبها مكان ما تحب"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextLink("رجوع") { persist(); state.screen = Screen.Home }
            Text(
                note.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = InkBlack,
                maxLines = 1,
                modifier = Modifier.weight(1f).clickable { draftTitle = note.title; renaming = true }.padding(horizontal = 10.dp),
            )
            Text("${pageIndex + 1}/${note.pages.size}", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 4.dp))
            // The tablet keeps its secondary actions as plain icons at the end of the same bar.
            ToolButton("mic", "تسجيل", width = 44.dp) { persist(); state.screen = Screen.Recorder(note.id) }
            ToolButton("people", "محضر", width = 44.dp) { persist(); state.screen = Screen.MinutesView(note.id) }
            ToolButton("sparkle", "مساعد", width = 44.dp) { persist(); state.screen = Screen.Assistant(note.id) }
            ToolButton("settings", "أدوات", width = 44.dp) { showTools = true }
        }

        // The tablet's tool row: thin icons with their names underneath, grouped by hairlines.
        LazyRow(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item { ToolButton("nib", "قلم", tool == InkTool.PEN) { toolName = InkTool.PEN.name; selection = emptyList() } }
            item { ToolButton("marker", "تظليل", tool == InkTool.HIGHLIGHTER) { toolName = InkTool.HIGHLIGHTER.name; selection = emptyList() } }
            item { ToolButton("eraser", "ممحاة", tool == InkTool.ERASER) { toolName = InkTool.ERASER.name; selection = emptyList() } }
            item {
                ToolButton("lasso", "تحديد", tool == InkTool.LASSO) {
                    toolName = InkTool.LASSO.name
                    selection = emptyList()
                }
            }
            item { ToolDivider() }
            item { ToolButton("undo", "تراجع", enabled = strokes.isNotEmpty()) { strokes.removeLastOrNull()?.let { redo.add(it); persist() } } }
            item { ToolButton("redo", "إعادة", enabled = redo.isNotEmpty()) { redo.removeLastOrNull()?.let { strokes.add(it); persist() } } }
        }

        // Pen colours and widths sit under the tools, like the tablet's ink strip.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (c in PEN_COLORS) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(20.dp))
                        .clickable { shadeIndex = PEN_COLORS.indexOf(c); toolName = InkTool.PEN.name },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(c)
                            .border(
                                width = if (shade == c) 1.5.dp else 0.dp,
                                color = InkBlack.copy(alpha = if (shade == c) 0.7f else 0f),
                                shape = RoundedCornerShape(11.dp),
                            ),
                    )
                }
            }
            ToolDivider()
            for (w in PEN_WIDTHS) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (width == w) InkBlack.copy(alpha = 0.07f) else Color.Transparent)
                        .clickable { widthIndex = PEN_WIDTHS.indexOf(w); toolName = InkTool.PEN.name },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size((w + 3).dp).clip(RoundedCornerShape(50)).background(InkBlack)) }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("الشكل", fontSize = 10.sp, color = InkBlack.copy(alpha = 0.45f))
            SegmentedControl(SHAPE_LABELS, SHAPE_OPTIONS.indexOf(shapeName)) { index ->
                shapeName = SHAPE_OPTIONS[index]
                if (shapeName != "FREE") {
                    toolName = InkTool.PEN.name
                    selection = emptyList()
                }
            }
        }

        // Tags: the tablet keeps them as small labels above the page.
        // Tags scroll sideways so a long list never pushes the add button off the screen.
        LazyRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(note.tags) { tag ->
                Box(
                    Modifier.height(48.dp).clickable { removingTag = tag }.padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.height(26.dp).clip(RoundedCornerShape(6.dp))
                            .background(InkBlack.copy(alpha = 0.05f))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("#$tag", fontSize = 10.sp, color = InkBlack.copy(alpha = 0.6f)) }
                }
            }
            item {
                Box(
                    Modifier.size(48.dp).clickable { draftTag = ""; tagDialog = true },
                    contentAlignment = Alignment.Center,
                ) { InkIcon("page_add", size = 16.dp, alpha = 0.45f) }
            }
        }

        if (selection.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("محدد: ${selection.size}", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.6f))
                TextLink("شيل") {
                    strokes.removeAll(selection.toSet())
                    selection = emptyList()
                    persist()
                }
                TextLink("بلاش") { selection = emptyList() }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
            PaperBackground(note.paper)
            InkCanvas(
                strokes = strokes,
                tool = tool,
                color = shade,
                baseWidth = width,
                onStrokeDone = { stroke -> strokes.add(stroke); redo.clear(); selection = emptyList(); persist() },
                penOnly = penOnly,
                shape = shape,
                selection = selection,
                onSelectionChange = { selection = it },
                onSelectionMoved = { persist() },
                modifier = Modifier.fillMaxSize(),
            )
            for (t in page.texts) {
                Text(
                    if (t.text.isBlank()) "نص" else t.text,
                    fontSize = t.sizeSp.sp,
                    color = if (t.text.isBlank()) InkBlack.copy(alpha = 0.35f) else InkBlack,
                    modifier = Modifier
                        .offset { IntOffset(t.x.roundToInt(), t.y.roundToInt()) }
                        .pointerInput(t.id) {
                            detectDragGestures(
                                onDragEnd = { persist() },
                            ) { change, drag ->
                                change.consume()
                                t.x += drag.x
                                t.y += drag.y
                            }
                        }
                        .clickable {
                            draftText = t.text
                            editingText = t
                        }
                        .padding(6.dp),
                )
            }
            for (img in page.images) {
                val bitmap: ImageBitmap? = remember(img.file) { loadImage(context, img.file) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "صورة في الملاحظة",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .offset { IntOffset(img.x.roundToInt(), img.y.roundToInt()) }
                            .size(img.width.dp, img.height.dp)
                            .pointerInput(img.id) {
                                detectDragGestures(
                                    onDragEnd = { persist() },
                                ) { change, drag ->
                                    change.consume()
                                    img.x += drag.x
                                    img.y += drag.y
                                }
                            },
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TextLink("كتابة") {
                val added = NoteText(x = 40f, y = 60f + page.texts.size * 70f, text = "")
                page.texts.add(added)
                draftText = ""
                editingText = added
            }
            TextLink("صورة") { pickImage.launch("image/*") }
            TextLink("صفحة جديدة") {
                note.pages.add(NotePage())
                state.saveNote(note)
                pageIndex = note.pages.lastIndex
            }
            TextLink("السابق", enabled = pageIndex > 0) { if (pageIndex > 0) pageIndex-- }
            TextLink("التالي", enabled = pageIndex < note.pages.lastIndex) { if (pageIndex < note.pages.lastIndex) pageIndex++ }
            Box(Modifier.weight(1f))
        }
    }

    if (tagDialog) {
        AlertDialog(
            onDismissRequest = { tagDialog = false },
            title = { Text("وسم", fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = draftTag,
                    onValueChange = { draftTag = it },
                    singleLine = true,
                    placeholder = { Text("مثال: اجتماع", fontSize = 13.sp) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (Tags.add(note.tags, draftTag)) persist()
                    tagDialog = false
                }) { Text("ضيف") }
            },
            dismissButton = { TextButton(onClick = { tagDialog = false }) { Text("بلاش") } },
        )
    }

    removingTag?.let { tag ->
        AlertDialog(
            onDismissRequest = { removingTag = null },
            title = { Text("تشيل الوسم؟", fontSize = 16.sp) },
            text = { Text("#$tag هيتشال من الملاحظة دي.", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    Tags.remove(note.tags, tag)
                    persist()
                    removingTag = null
                }) { Text("شيله") }
            },
            dismissButton = { TextButton(onClick = { removingTag = null }) { Text("بلاش") } },
        )
    }

    editingText?.let { item ->
        AlertDialog(
            onDismissRequest = { editingText = null },
            title = { Text("نص", fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("اكتب هنا", fontSize = 13.sp) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = draftText.trim()
                    if (clean.isEmpty()) {
                        page.texts.remove(item)
                    } else {
                        item.text = clean
                    }
                    editingText = null
                    persist()
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { editingText = null }) { Text("بلاش") } },
        )
    }

    if (showTools) {
        ToolsSheet(
            note = note,
            onClose = { showTools = false },
            onPaper = { note.paper = it; state.saveNote(note) },
            onMarker = { note.marker = it; state.saveNote(note) },
            onRecord = { persist(); showTools = false; state.screen = Screen.Recorder(note.id) },
            onMinutes = { persist(); showTools = false; state.screen = Screen.MinutesView(note.id) },
            onAssistant = { persist(); showTools = false; state.screen = Screen.Assistant(note.id) },
            onExportWord = {
                showTools = false
                if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            // Writing the document reads every stroke: keep it off the main thread.
                            val file = withContext(Dispatchers.IO) { Docx.export(context, note) }
                            if (file != null) {
                                message = "اتحفظ: ${file.name}"
                                runCatching { Export.share(context, file) }
                            } else {
                                message = "التصدير فشل"
                            }
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            penOnly = penOnly,
            onPenOnly = { value -> penOnly = value; state.settings.penOnly = value },
            onRecognize = { showTools = false; recognizePage() },
            recognizeEnabled = !busy && strokes.isNotEmpty(),
            onExport = {
                showTools = false
                if (!busy) {
                    busy = true
                    scope.launch {
                        try {
                            val file = withContext(Dispatchers.IO) { Export.exportPdf(context, note) }
                            if (file != null) {
                                message = "اتحفظ: ${file.name}"
                                runCatching { Export.share(context, file) }
                            } else {
                                message = "التصدير فشل"
                            }
                        } finally {
                            busy = false
                        }
                    }
                }
            },
        )
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            confirmButton = {
                TextButton(onClick = {
                    val clean = draftTitle.trim()
                    note.title = if (clean.isEmpty()) "ملاحظة" else clean
                    renaming = false
                    state.saveNote(note)
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("إلغاء") } },
            title = { Text("اسم الملاحظة") },
            text = { OutlinedTextField(value = draftTitle, onValueChange = { draftTitle = it }, singleLine = true) },
        )
    }

    val text = message
    if (text != null) {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text("تمام") } },
            title = { Text("الملاحظة") },
            text = { Text(text) },
        )
    }
}

@Composable
private fun ToolsSheet(
    note: Note,
    onClose: () -> Unit,
    onPaper: (PaperStyle) -> Unit,
    onMarker: (NoteMarker) -> Unit,
    onRecord: () -> Unit,
    onMinutes: () -> Unit,
    onAssistant: () -> Unit,
    onExport: () -> Unit,
    onExportWord: () -> Unit,
    penOnly: Boolean,
    onPenOnly: (Boolean) -> Unit,
    onRecognize: () -> Unit,
    recognizeEnabled: Boolean,
) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("تمام") } },
        title = { Text("أدوات") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الورق", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("مسطر", note.paper == PaperStyle.RULED) { onPaper(PaperStyle.RULED) }
                    Chip("مربعات", note.paper == PaperStyle.GRID) { onPaper(PaperStyle.GRID) }
                    Chip("نقط", note.paper == PaperStyle.DOTTED) { onPaper(PaperStyle.DOTTED) }
                    Chip("فاضي", note.paper == PaperStyle.BLANK) { onPaper(PaperStyle.BLANK) }
                }
                Text("العلامة", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("عادي", note.marker == NoteMarker.NONE) { onMarker(NoteMarker.NONE) }
                    ChipIcon("عنوان", "title", note.marker == NoteMarker.HEADING) { onMarker(NoteMarker.HEADING) }
                    ChipIcon("مهمة", "check", note.marker == NoteMarker.TASK) { onMarker(NoteMarker.TASK) }
                    ChipIcon("نجمة", "star", note.marker == NoteMarker.STAR) { onMarker(NoteMarker.STAR) }
                }
                Text("الكتابة", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("بالقلم بس", penOnly) { onPenOnly(!penOnly) }
                    if (recognizeEnabled) {
                        ChipIcon("تحويل لنص", "sparkle", false, onRecognize)
                    } else {
                        Chip("تحويل لنص", false) { }
                    }
                }
                Text("الأدوات", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipIcon("تسجيل", "mic", false, onRecord)
                    ChipIcon("محضر", "people", false, onMinutes)
                    ChipIcon("مساعد", "sparkle", false, onAssistant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipIcon("PDF", "pdf", false, onExport)
                    ChipIcon("Word", "word", false, onExportWord)
                }
            }
        },
    )
}

/** Pictures live inside the app's own folder; a note only ever stores the file name. */
private fun loadImage(context: android.content.Context, file: String): ImageBitmap? = runCatching {
    val dir = File(context.filesDir, "images")
    BitmapFactory.decodeFile(File(dir, file).absolutePath)?.asImageBitmap()
}.getOrNull()

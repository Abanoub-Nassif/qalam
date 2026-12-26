package com.inkwell.notes.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Settings
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import com.inkwell.notes.data.Backup
import com.inkwell.notes.data.BackupPreview
import com.inkwell.notes.data.Lock

@Composable
fun SettingsScreen(state: AppState) {
    var key by remember { mutableStateOf(state.settings.geminiKey) }
    var model by remember { mutableStateOf(state.settings.geminiModel) }
    var font by remember { mutableStateOf(state.settings.readingFontSp) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    // Reading and checking a backup happens off the main thread: a big file on a slow provider
    // must not freeze the screen.
    var working by remember { mutableStateOf(false) }
    var pinDialog by remember { mutableStateOf(false) }
    var pinDraft by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var hasPin by remember { mutableStateOf(state.settings.hasPin) }
    var showKey by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                working = true
                val result = withContext(Dispatchers.IO) { runCatching { Backup.export(context, uri) } }
                working = false
                backupMessage = result.fold(
                    { "النسخة اتعملت: ${it.notes} ملاحظة، ${it.recordings} تسجيل، ${it.tasks} مهمة، ${it.bytes / 1024} ك.ب." },
                    { "فشل: ${it.message}" },
                )
            }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }
    var saved by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Paper)) {
        ScreenHeader(title = "إعدادات", subtitle = "المفتاح بيتحفظ على الجهاز بس")
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text("مفتاح Gemini", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it; saved = false },
                    placeholder = { Text("AIza…", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    // The key stays hidden unless the user asks to see it.
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(
                            if (showKey) "إخفاء" else "إظهار",
                            fontSize = 11.sp,
                            color = InkBlack.copy(alpha = 0.55f),
                            modifier = Modifier.clickable { showKey = !showKey }.padding(6.dp),
                        )
                    },
                )
            }
            Column {
                Text("الموديل", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; saved = false },
                    placeholder = { Text(Settings.DEFAULT_MODEL, fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("حجم خط القراءة: $font", fontSize = 13.sp, color = InkBlack)
                Text("  -  ", fontSize = 14.sp, modifier = Modifier.clickable { if (font > 12) font-- })
                Text("  +  ", fontSize = 14.sp, modifier = Modifier.clickable { if (font < 30) font++ })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (saved) "اتحفظ" else "احفظ") {
                    state.settings.geminiKey = key
                    state.settings.geminiModel = model
                    state.settings.readingFontSp = font
                    saved = true
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillIcon("نسخة احتياطية", "share", enabled = !working) {
                    if (!working) createBackup.launch(Backup.suggestedName())
                }
                PillIcon("استعادة", "undo", enabled = !working) {
                    if (!working) openBackup.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillIcon(if (hasPin) "غيّر الـPIN" else "حط PIN", "check", enabled = true) {
                    pinDraft = ""
                    pinError = null
                    pinDialog = true
                }
                if (hasPin) {
                    PillIcon("شيل القفل", "trash", enabled = true) {
                        state.settings.clearPin()
                        hasPin = false
                    }
                }
            }
            if (working) {
                Text("بيشتغل…", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.6f))
            }
            backupMessage?.let {
                Text(it, fontSize = 11.sp, color = InkBlack.copy(alpha = 0.6f))
            }
            Text(
                "التفريغ والمحاضر والمساعد بيستخدموا Gemini. المفتاح مش بيتحط في الريبو ولا بيتبعت لأي حاجة غير جوجل.",
                fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f),
            )
            Text("الموديل الافتراضي: ${Settings.DEFAULT_MODEL}", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.4f))
            Text("الإصدار ${com.inkwell.notes.BuildConfig.VERSION_NAME}", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.4f), fontWeight = FontWeight.Medium)
        }
    }

    if (pinDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text(if (hasPin) "تغيير الـPIN" else "قفل التطبيق", fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("من ٤ لـ٨ أرقام. هيتطلب كل مرة تفتح التطبيق.", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f))
                    OutlinedTextField(
                        value = pinDraft,
                        onValueChange = { value ->
                            if (value.length <= 8 && value.all { it.isDigit() }) {
                                pinDraft = value
                                pinError = null
                            }
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    pinError?.let { Text(it, fontSize = 11.sp, color = InkBlack.copy(alpha = 0.7f)) }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    if (!Lock.acceptable(pinDraft)) {
                        pinError = "لازم من ٤ لـ٨ أرقام"
                    } else {
                        state.settings.setPin(pinDraft)
                        hasPin = true
                        pinDialog = false
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pinDialog = false }) { Text("بلاش") }
            },
        )
    }

    pendingRestore?.let { uri ->
        LaunchedEffect(uri) {
            checking = true
            preview = null
            previewError = null
            val result = withContext(Dispatchers.IO) { runCatching { Backup.inspect(context, uri) } }
            preview = result.getOrNull()
            previewError = result.exceptionOrNull()?.message
            checking = false
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = {
                Text(
                    when {
                        checking -> "بيتحقق من الملف"
                        preview == null -> "الملف مش صالح"
                        else -> "استعادة نسخة"
                    },
                    fontSize = 16.sp,
                )
            },
            text = {
                val shown = preview
                Text(
                    if (checking) {
                        "بقرا الملف وأتأكد إنه سليم…"
                    } else if (shown == null) {
                        val why = previewError ?: "مش قادر أقرا الملف ده"
                        "$why\n\nالاستعادة مقفولة لحد ما تختار نسخة سليمة."
                    } else {
                        val lines = mutableListOf(
                            "النسخة فيها ${shown.notes} ملاحظة و${shown.recordings} تسجيل و${shown.tasks} مهمة.",
                            "دلوقتي عندك ${shown.currentNotes} ملاحظة و${shown.currentRecordings} تسجيل و${shown.currentTasks} مهمة.",
                        )
                        if (shown.removed > 0) {
                            lines += "${shown.removed} ملف موجود عندك مش في النسخة وهيتشال."
                        }
                        lines += "الاستعادة بتستبدل اللي عندك باللي في النسخة بالظبط، مش بتضيف عليه."
                        lines.joinToString("\n\n")
                    },
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = preview != null && !checking && !working,
                    onClick = {
                        val target = uri
                        val expected = preview?.fingerprint
                        pendingRestore = null
                        scope.launch {
                            working = true
                            val result = withContext(Dispatchers.IO) {
                                runCatching { Backup.restore(context, target, expected) }
                            }
                            working = false
                            // Whatever happened, the disk is the truth: read it back so the app never
                            // shows a state that a failed attempt left behind.
                            state.reload()
                            backupMessage = result.fold(
                                { "اترجعت: ${it.notes} ملاحظة، ${it.recordings} تسجيل، ${it.tasks} مهمة." },
                                { "فشلت الاستعادة: ${it.message}" },
                            )
                        }
                    },
                ) { Text("استعيد") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingRestore = null }) { Text("بلاش") }
            },
        )
    }
}

package com.inkwell.notes.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.Recorder
import com.inkwell.notes.data.Recording
import com.inkwell.notes.service.RecordingService
import java.io.File
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RecordScreen(state: AppState, note: Note) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dir = remember { File(context.filesDir, "recordings").apply { mkdirs() } }

    var active by remember { mutableStateOf(Recorder.isActive()) }
    var startedAt by remember { mutableStateOf(0L) }
    var elapsed by remember { mutableStateOf(0L) }
    var level by remember { mutableStateOf(0f) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var openTranscript by remember { mutableStateOf<Recording?>(null) }
    var editingTranscript by remember { mutableStateOf(false) }
    var draftTranscript by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    val items = state.recordingsFor(note.id)

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "التسجيل محتاج إذن المايك."
    }

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val id = Recorder.start(context, dir, note.id)
        if (id == null) {
            message = "مش قادر أبدأ التسجيل."
            return
        }
        state.beginRecording(id, note.id)
        RecordingService.start(context)
        startedAt = System.currentTimeMillis()
        active = true
        elapsed = 0L
    }

    fun stop() {
        val recording = Recorder.stop()
        RecordingService.stop(context)
        active = false
        currentId = null
        startedAt = 0L
        elapsed = 0L
        level = 0f
        if (recording != null) message = "التسجيل اتحفظ."
    }

    fun playFrom(recording: Recording, fromMs: Long) {
        runCatching { player?.release() }
        player = null
        playing = null
        val mp = MediaPlayer()
        runCatching {
            mp.setDataSource(recording.path)
            mp.prepare()
            mp.seekTo(fromMs.coerceAtLeast(0L).toInt())
            mp.start()
            player = mp
            playing = recording.id
            mp.setOnCompletionListener { playing = null }
        }.onFailure { message = "مش قادر أشغّل التسجيل." }
    }

    fun play(recording: Recording) {
        if (playing == recording.id) {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            playing = null
            return
        }
        runCatching { player?.release() }
        val mp = MediaPlayer()
        runCatching {
            mp.setDataSource(recording.path)
            mp.prepare()
            mp.start()
            player = mp
            playing = recording.id
            mp.setOnCompletionListener {
                playing = null
            }
        }.onFailure { message = "مش قادر أشغّل التسجيل." }
    }

    fun transcribe(recording: Recording) {
        state.withConsent {
            busy = true
            scope.launch {
                runCatching { state.gemini.transcribe(File(recording.path), recording.durationMs) }
                    .onSuccess { lines ->
                        recording.lines = lines
                        recording.transcript = com.inkwell.notes.data.Transcript.plain(lines)
                        state.updateRecording(recording)
                        note.transcript = recording.transcript
                        state.saveNote(note)
                        message = "التفريغ جاهز — اضغط على السطر تسمع لحظته."
                    }
                    .onFailure { message = it.message ?: "فشل التفريغ." }
                busy = false
            }
        }
    }

    LaunchedEffect(active) {
        while (active) {
            delay(120)
            elapsed = Recorder.elapsedMs()
            level = Recorder.amplitude() / 32767f
            active = Recorder.isActive()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Leaving the screen does not stop the recording: the service owns it now.
            runCatching { player?.release() }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("رجوع", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { state.screen = Screen.Editor(note.id) }.padding(6.dp))
            Text(note.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkBlack,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Text(if (busy) "..." else "تفريغ", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable(enabled = !busy && items.isNotEmpty()) { items.firstOrNull()?.let { transcribe(it) } }.padding(6.dp))
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatClock(elapsed), fontSize = 42.sp, fontWeight = FontWeight.Light, color = InkBlack)
            Box(
                Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(InkBlack.copy(alpha = 0.08f)),
            ) {
                Box(Modifier.fillMaxWidth(level.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(InkBlack.copy(alpha = 0.5f)))
            }
            Box(
                Modifier.padding(top = 16.dp).size(68.dp).clip(RoundedCornerShape(34.dp))
                    .background(if (!active) InkBlack else Color(0xFFB3261E))
                    .clickable { if (!active) start() else stop() },
                contentAlignment = Alignment.Center,
            ) { Text(if (!active) "ابدأ" else "وقف", color = PaperCard, fontSize = 14.sp) }
        }

        if (state.recoveredCount > 0) {
            CardBox(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkIcon("check", size = 18.dp, alpha = 0.7f)
                    Text(
                        "لقيت ${state.recoveredCount} تسجيل اتقطع (التطبيق اتقفل أثناءه) واستعدته. شغّله أو فرّغه.",
                        fontSize = 12.sp, color = InkBlack, modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }

        if (!note.transcript.isNullOrBlank()) {
            CardBox(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column {
                    Text("التفريغ", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                    Text(note.transcript.orEmpty().take(600), fontSize = 12.sp, color = InkBlack)
                    Text("افتح المحضر", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.6f),
                        modifier = Modifier.clickable { state.screen = Screen.MinutesView(note.id) }.padding(top = 6.dp))
                }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionTitle("التسجيلات") }
            items(items, key = { it.id }) { r ->
                CardBox(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(formatClock(r.durationMs), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkBlack)
                            Text(formatDate(r.createdAt), fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                            if (r.transcript != null) {
                                Text(
                                    "متفّرغ — اضغط تسمع لحظة أي سطر",
                                    fontSize = 10.sp,
                                    color = InkBlack.copy(alpha = 0.5f),
                                    modifier = Modifier.clickable {
                                        draftTranscript = r.transcript.orEmpty()
                                        editingTranscript = false
                                        openTranscript = r
                                    },
                                )
                            }
                        }
                        IconLink(if (playing == r.id) "pause" else "play", label = if (playing == r.id) "إيقاف" else "تشغيل") { play(r) }
                        IconLink("sparkle", label = "تفريغ") { transcribe(r) }
                        IconLink("trash", label = "حذف") { state.deleteRecording(r) }
                    }
                }
            }
            item { VSpace(24.dp) }
        }
    }

    openTranscript?.let { recording ->
        AlertDialog(
            onDismissRequest = { openTranscript = null },
            title = { Text(if (editingTranscript) "تعديل التفريغ" else "التفريغ", fontSize = 16.sp) },
            text = {
                if (editingTranscript) {
                    OutlinedTextField(
                        value = draftTranscript,
                        onValueChange = { draftTranscript = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        for (line in recording.lines) {
                            Row(
                                Modifier.fillMaxWidth().clickable { playFrom(recording, line.timeMs) }.padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    com.inkwell.notes.data.Transcript.format(line.timeMs),
                                    fontSize = 11.sp,
                                    color = InkBlack.copy(alpha = 0.45f),
                                )
                                Text(line.text, fontSize = 13.sp, color = InkBlack)
                            }
                        }
                        if (recording.lines.isEmpty()) {
                            Text(recording.transcript.orEmpty(), fontSize = 13.sp, color = InkBlack)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (editingTranscript) {
                        val text = draftTranscript.trim()
                        recording.transcript = text
                        recording.lines = com.inkwell.notes.data.Transcript.parse(text)
                        state.updateRecording(recording)
                        note.transcript = text
                        state.saveNote(note)
                        editingTranscript = false
                    } else {
                        draftTranscript = recording.transcript.orEmpty()
                        editingTranscript = true
                    }
                }) { Text(if (editingTranscript) "حفظ" else "تعديل") }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (editingTranscript) editingTranscript = false else openTranscript = null
                }) { Text("بلاش") }
            },
        )
    }

    val text = message
    if (text != null) {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text("تمام") } },
            title = { Text("تسجيل") },
            text = { Text(text) },
        )
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000).toInt()
    return "%02d:%02d".format(total / 60, total % 60)
}

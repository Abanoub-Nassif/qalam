package com.inkwell.notes.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.inkwell.notes.data.Recording
import java.io.File
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RecordScreen(state: AppState, note: Note) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dir = remember { File(context.filesDir, "recordings").apply { mkdirs() } }

    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var startedAt by remember { mutableStateOf(0L) }
    var elapsed by remember { mutableStateOf(0L) }
    var level by remember { mutableStateOf(0f) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    val items = state.recordingsFor(note.id)

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "التسجيل محتاج إذن المايك."
    }

    fun stop() {
        val rec = recorder ?: return
        recorder = null
        runCatching { rec.stop() }
        runCatching { rec.release() }
        val id = currentId ?: return
        val recording = Recording(
            id = id,
            noteId = note.id,
            path = File(dir, "$id.aac").absolutePath,
            createdAt = startedAt,
            durationMs = if (startedAt > 0) System.currentTimeMillis() - startedAt else 0L,
        )
        state.saveRecording(recording)
        state.finishRecording(id)
        currentId = null
        startedAt = 0L
        elapsed = 0L
        level = 0f
    }

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val id = UUID.randomUUID().toString()
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            // ADTS frames stand on their own, so a recording cut off by a crash or a kill is still
            // playable and still transcribes. An MP4 would lose its moov atom and be unreadable.
            rec.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44100)
            rec.setAudioEncodingBitRate(96000)
            rec.setOutputFile(File(dir, "$id.aac").absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            currentId = id
            state.beginRecording(id, note.id)
            startedAt = System.currentTimeMillis()
            elapsed = 0L
        } catch (t: Throwable) {
            runCatching { rec.release() }
            message = t.message ?: "مش قادر أبدأ التسجيل."
        }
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

    var consentFor by remember { mutableStateOf<Recording?>(null) }

    fun transcribe(recording: Recording) {
        if (!state.settings.geminiConsent) {
            consentFor = recording
            return
        }
        busy = true
        scope.launch {
            runCatching { state.gemini.transcribe(File(recording.path)) }
                .onSuccess {
                    recording.transcript = it
                    state.updateRecording(recording)
                    note.transcript = it
                    state.saveNote(note)
                    message = "التفريغ جاهز."
                }
                .onFailure { message = it.message ?: "فشل التفريغ." }
            busy = false
        }
    }

    LaunchedEffect(recorder) {
        while (recorder != null) {
            delay(120)
            elapsed = System.currentTimeMillis() - startedAt
            level = runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { player?.release() }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("رجوع", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { if (recorder != null) stop(); state.screen = Screen.Editor(note.id) }.padding(6.dp))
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
                    .background(if (recorder == null) InkBlack else Color(0xFFB3261E))
                    .clickable { if (recorder == null) start() else stop() },
                contentAlignment = Alignment.Center,
            ) { Text(if (recorder == null) "ابدأ" else "وقف", color = PaperCard, fontSize = 14.sp) }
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
                            if (r.transcript != null) Text("متفّرغ", fontSize = 10.sp, color = InkBlack.copy(alpha = 0.5f))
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

    consentFor?.let { pending ->
        GeminiConsentDialog(
            onAccept = {
                state.settings.geminiConsent = true
                consentFor = null
                transcribe(pending)
            },
            onDismiss = { consentFor = null },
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

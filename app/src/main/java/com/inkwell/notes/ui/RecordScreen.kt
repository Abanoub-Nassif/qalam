package com.inkwell.notes.ui

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.inkwell.notes.data.RecordingStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.delay

@Composable
fun RecordScreen(note: Note, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { RecordingStore(File(context.filesDir, "recordings")) }
    val items = remember(note.id) { mutableStateListOf<Recording>().also { it.addAll(store.forNote(note.id)) } }

    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var startedAt by remember { mutableStateOf(0L) }
    var elapsed by remember { mutableStateOf(0L) }
    var level by remember { mutableStateOf(0f) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "التسجيل محتاج إذن المايك"
    }

    fun stop() {
        val rec = recorder ?: return
        recorder = null
        runCatching { rec.stop() }
        runCatching { rec.release() }
        val id = currentId ?: return
        val file = store.newFile(id)
        val duration = if (startedAt > 0) System.currentTimeMillis() - startedAt else 0L
        val recording = Recording(id = id, noteId = note.id, path = file.absolutePath,
            createdAt = startedAt, durationMs = duration)
        store.save(recording)
        items.add(0, recording)
        currentId = null
        startedAt = 0L
        elapsed = 0L
        level = 0f
    }

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val id = UUID.randomUUID().toString()
        val file = store.newFile(id)
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44100)
            rec.setAudioEncodingBitRate(96000)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            currentId = id
            startedAt = System.currentTimeMillis()
            elapsed = 0L
        } catch (t: Throwable) {
            runCatching { rec.release() }
            message = t.message ?: "مش قادر أبدأ التسجيل"
        }
    }

    LaunchedEffect(recorder) {
        while (recorder != null) {
            delay(100)
            elapsed = System.currentTimeMillis() - startedAt
            level = runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("رجوع", fontSize = 14.sp, color = InkBlack.copy(alpha = 0.6f),
                modifier = Modifier.clickable { if (recorder != null) stop(); onBack() }.padding(6.dp))
            Text(note.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = InkBlack,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatClock(elapsed), fontSize = 46.sp, fontWeight = FontWeight.Light, color = InkBlack)
            Box(
                Modifier.fillMaxWidth().height(10.dp).padding(top = 6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(InkBlack.copy(alpha = 0.08f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(level.coerceIn(0.02f, 1f)).height(10.dp)
                        .clip(RoundedCornerShape(5.dp)).background(InkBlack.copy(alpha = 0.55f)),
                )
            }
            Box(
                Modifier.padding(top = 22.dp).size(76.dp)
                    .clip(RoundedCornerShape(38.dp))
                    .background(if (recorder == null) InkBlack else Color(0xFFB3261E))
                    .clickable { if (recorder == null) start() else stop() },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (recorder == null) "ابدأ" else "وقف", color = PaperCard, fontSize = 15.sp)
            }
            Text(
                "الصوت بيتسجل على الجهاز، مش بيطلع ولا بيتبعت.",
                fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f),
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        Text("التسجيلات", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 6.dp))

        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in items) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PaperCard)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(formatClock(r.durationMs), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = InkBlack)
                        Text(formatDate(r.createdAt), fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f))
                        if (r.transcript != null) {
                            Text(r.transcript ?: "", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.7f))
                        }
                    }
                    Text(
                        if (r.transcript == null) "تفريغ" else "تم",
                        fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f),
                        modifier = Modifier.clickable {
                            message = "التفريغ لسه مش موصول: محتاج مفتاح خدمة التفريغ على الجهاز. التسجيل نفسه محفوظ."
                        }.padding(8.dp),
                    )
                    Text("حذف", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.4f),
                        modifier = Modifier.clickable { store.delete(r); items.remove(r) }.padding(8.dp))
                }
            }
        }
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
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(m, s)
}

package com.inkwell.notes.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Reminders
import com.inkwell.notes.data.Repeat
import com.inkwell.notes.data.TaskItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

@Composable
fun ScheduleScreen(state: AppState) {
    var adding by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    val context = LocalContext.current
    // Asked the first time a task is created, not on the first launch: by then a reminder means
    // something to the person reading it.
    var askForNotifications by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val open = state.tasks.filter { !it.done }
    val done = state.tasks.filter { it.done }
    val today = Calendar.getInstance()
    val monthName = SimpleDateFormat("MMMM yyyy", Locale("ar")).format(today.time)

    Column(Modifier.fillMaxSize().background(Paper)) {
        ScreenHeader(
            title = "الجدول",
            subtitle = "$monthName · ${open.size} مهمة مفتوحة",
            actions = {
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(InkBlack)
                        .clickable { adding = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) { Text("+ مهمة", fontSize = 12.sp, color = PaperCard) }
            },
        )

        MonthStrip(today)

        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionTitle("المهام") }
            if (open.isEmpty()) {
                item {
                    CardBox(Modifier.fillMaxWidth()) {
                        Text("مفيش مهام. ضيف واحدة أو حوّل مهمة من محضر.", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.6f))
                    }
                }
            }
            items(open, key = { it.id }) { task -> TaskRow(state, task) }
            if (done.isNotEmpty()) {
                item { SectionTitle("خلصت") }
                items(done, key = { it.id }) { task -> TaskRow(state, task) }
            }
            item { VSpace(24.dp) }
        }
    }

    if (askForNotifications) {
        NotificationsDialog(
            onAllow = {
                askForNotifications = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = { askForNotifications = false },
        )
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            confirmButton = {
                TextButton(onClick = {
                    val t = title.trim()
                    if (t.isNotEmpty()) {
                        state.upsertTask(TaskItem(id = UUID.randomUUID().toString(), title = t, dueAt = System.currentTimeMillis()))
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !Reminders.notificationsAllowed(context)
                        ) {
                            askForNotifications = true
                        }
                    }
                    title = ""
                    adding = false
                }) { Text("أضف") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("إلغاء") } },
            title = { Text("مهمة جديدة") },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true) },
        )
    }
}

@Composable
private fun NotificationsDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تنبيه المهام", fontSize = 16.sp) },
        text = {
            Text(
                "لو سمحت للتنبيهات، هيوصلك إشعار في ميعاد كل مهمة، وبيفضل شغال بعد ما تقفل التطبيق أو تعيد تشغيل الموبايل.",
                fontSize = 13.sp,
            )
        },
        confirmButton = { TextButton(onClick = onAllow) { Text("اسمح") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("مش دلوقتي") } },
    )
}

@Composable
private fun MonthStrip(today: Calendar) {
    val cal = today.clone() as Calendar
    cal.set(Calendar.DAY_OF_MONTH, 1)
    // Saturday is the first column here, so Saturday (7) is offset 0.
    val firstDow = cal.get(Calendar.DAY_OF_WEEK) % 7
    val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val cells = List(firstDow) { 0 } + (1..days).toList()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (d in listOf("س", "ح", "ن", "ث", "ر", "خ", "ج")) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(d, fontSize = 10.sp, color = InkBlack.copy(alpha = 0.4f))
                }
            }
        }
        // Every cell takes the same width, including the blanks before day one, so the numbers stay
        // under their weekday instead of spreading across the row.
        for (row in cells.chunked(7)) {
            Row(Modifier.fillMaxWidth()) {
                for (cell in row) {
                    val isToday = cell == today.get(Calendar.DAY_OF_MONTH)
                    Box(
                        Modifier.weight(1f).height(32.dp).padding(2.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (isToday) InkBlack.copy(alpha = 0.1f) else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (cell == 0) "" else "$cell", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.7f))
                    }
                }
                // A short last row keeps its own columns instead of stretching.
                repeat(7 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TaskRow(state: AppState, task: TaskItem) {
    CardBox(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(InkBlack.copy(alpha = 0.06f))
                    .clickable { state.upsertTask(task.copy(done = !task.done)) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) { InkIcon("check", size = 18.dp, alpha = if (task.done) 0.85f else 0.22f) }
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    fontSize = 13.sp,
                    fontWeight = if (task.focus) FontWeight.SemiBold else FontWeight.Normal,
                    color = InkBlack.copy(alpha = if (task.done) 0.45f else 0.9f),
                )
                Row(
                    Modifier.clickable {
                        state.upsertTask(task.copy(repeat = Repeat.cycle(task.repeat)))
                    }.padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    InkIcon("redo", size = 12.dp, alpha = 0.35f)
                    Text(
                        Repeat.label(task.repeat),
                        fontSize = 10.sp,
                        color = InkBlack.copy(alpha = 0.45f),
                    )
                    if (!task.done && task.dueAt in 1 until System.currentTimeMillis()) {
                        Text("متأخرة", fontSize = 10.sp, color = Color(0xFF9B2C2C).copy(alpha = 0.8f))
                    }
                }
            }
            Box(Modifier.clickable { state.upsertTask(task.copy(focus = !task.focus)) }.padding(6.dp)) {
                InkIcon("star", size = 18.dp, alpha = if (task.focus) 0.8f else 0.28f)
            }
            Box(Modifier.clickable { state.deleteTask(task.id) }.padding(4.dp)) {
                InkIcon("trash", size = 17.dp, alpha = 0.35f)
            }
        }
    }
}

package com.inkwell.notes.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.Settings

@Composable
fun SettingsScreen(state: AppState) {
    var key by remember { mutableStateOf(state.settings.geminiKey) }
    var model by remember { mutableStateOf(state.settings.geminiModel) }
    var font by remember { mutableStateOf(state.settings.readingFontSp) }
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
            Text(
                "التفريغ والمحاضر والمساعد بيستخدموا Gemini. المفتاح مش بيتحط في الريبو ولا بيتبعت لأي حاجة غير جوجل.",
                fontSize = 11.sp, color = InkBlack.copy(alpha = 0.5f),
            )
            Text("الموديل الافتراضي: ${Settings.DEFAULT_MODEL}", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.4f))
            Text("الإصدار ${com.inkwell.notes.BuildConfig.VERSION_NAME}", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.4f), fontWeight = FontWeight.Medium)
        }
    }
}

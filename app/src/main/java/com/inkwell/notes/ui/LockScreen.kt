package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only thing on screen while the app is locked. Nothing else is composed, and no note is read
 * from disk until the PIN is right.
 *
 * A wrong PIN costs the next attempt time, doubling each time up to half a minute, so a four digit
 * PIN cannot be walked through in a minute. The hash itself runs off the UI thread.
 */
@Composable
fun LockScreen(
    damaged: Boolean,
    initialFails: Int,
    initialUntil: Long,
    onWrong: () -> Long,
    onUnlock: () -> Unit,
    onCheck: suspend (String) -> Boolean,
) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var attempts by remember { mutableStateOf(initialFails) }
    var waitUntil by remember { mutableLongStateOf(initialUntil) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(waitUntil) {
        while (System.currentTimeMillis() < waitUntil) {
            now = System.currentTimeMillis()
            delay(200)
        }
        now = System.currentTimeMillis()
    }
    val waiting = waitUntil > now

    Column(
        Modifier.fillMaxSize().background(Paper).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Inkwell مقفول", fontSize = 22.sp, color = InkBlack, fontWeight = FontWeight.Medium)
        Text(
            if (damaged) "الـPIN المخزّن تالف، ومش هينفتح. لازم تمسح بيانات التطبيق من إعدادات النظام."
            else "اكتب الـPIN بتاعك عشان تفتح الملاحظات.",
            fontSize = 13.sp,
            color = InkBlack.copy(alpha = 0.65f),
        )
        OutlinedTextField(
            value = pin,
            onValueChange = { value ->
                if (value.length <= 8 && value.all { it.isDigit() }) {
                    pin = value
                    wrong = false
                }
            },
            singleLine = true,
            enabled = !damaged,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        if (wrong) {
            Text("الـPIN غلط. جرّب تاني.", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.7f))
        }
        if (waiting) {
            val left = ((waitUntil - now) / 1000) + 1
            Text("استنى $left ثانية قبل المحاولة الجاية.", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.55f))
        }
        PillButton("افتح", enabled = !damaged && pin.length >= 4 && !waiting && !checking) {
            if (checking) return@PillButton
            checking = true
            scope.launch {
                val ok = withContext(Dispatchers.Default) { onCheck(pin) }
                checking = false
                if (ok) {
                    onUnlock()
                } else {
                    wrong = true
                    pin = ""
                    attempts++
                    // The wait is written down, so closing the app does not clear it.
                    waitUntil = onWrong()
                    now = System.currentTimeMillis()
                }
            }
        }
    }
}

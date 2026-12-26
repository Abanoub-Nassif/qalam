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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The only thing on screen while the app is locked. Nothing else is composed until the PIN fits. */
@Composable
fun LockScreen(onUnlock: () -> Unit, onCheck: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Paper).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Inkwell مقفول", fontSize = 22.sp, color = InkBlack, fontWeight = FontWeight.Medium)
        Text("اكتب الـPIN بتاعك عشان تفتح الملاحظات.", fontSize = 13.sp, color = InkBlack.copy(alpha = 0.65f))
        OutlinedTextField(
            value = pin,
            onValueChange = { value ->
                if (value.length <= 8 && value.all { it.isDigit() }) {
                    pin = value
                    wrong = false
                }
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        if (wrong) {
            Text("الـPIN غلط. جرّب تاني.", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.7f))
        }
        PillButton("افتح", enabled = pin.length >= 4) {
            if (onCheck(pin)) {
                onUnlock()
            } else {
                wrong = true
                pin = ""
            }
        }
    }
}

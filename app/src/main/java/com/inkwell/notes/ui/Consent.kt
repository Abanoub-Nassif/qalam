package com.inkwell.notes.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Shown once, the first time the user asks for a transcription. It says exactly what leaves the
 * phone and only runs when they say yes.
 */
@Composable
fun GeminiConsentDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("قبل ما نفرّغ", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Text(
                "التسجيل الصوتي، والنص اللي بيطلع منه، بيتبعتوا لـ Google Gemini — خدمة ذكاء اصطناعي على النت — عشان يتحوّلوا لكلام مكتوب.\n\n" +
                    "ده بيحصل بس لما تدوس «تفريغ». مش بيتبعت حاجة لوحدها.\n\n" +
                    "ملاحظاتك وكتابتك بتفضل على الجهاز ومش بتتبعت لحد.",
                fontSize = 13.sp,
                lineHeight = 21.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onAccept) { Text("موافق، فرّغ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("مش دلوقتي") }
        },
    )
}

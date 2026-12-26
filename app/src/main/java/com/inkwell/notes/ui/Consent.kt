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
                "اللي بيتبعت لـ Google Gemini — خدمة ذكاء اصطناعي على النت — وبيحصل بس لما تدوس إنت:\n\n" +
                    "• التسجيل الصوتي والنص اللي بيطلع منه، لما تطلب تفريغ.\n" +
                    "• نص الملاحظة، لما تطلب محضر، أو تسأل المساعد، أو تطلب ترتيب أو ترجمة.\n\n" +
                    "مش بيتبعت حاجة لوحدها، ومفيش حاجة بتتبعت غير في الحالات اللي فوق.\n\n" +
                    "ملاحظاتك وكتابتك بتفضل على الجهاز.",
                fontSize = 13.sp,
                lineHeight = 21.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onAccept) { Text("موافق") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("مش دلوقتي") }
        },
    )
}

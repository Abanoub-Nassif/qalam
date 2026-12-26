package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shown instead of the app when an interrupted restore could not be put back. Nothing here writes
 * anything: the user can only try again, so a half-swapped set of folders is never edited.
 */
@Composable
fun RecoveryFailedScreen(reason: String?, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Paper).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("بياناتك محتاجة تتظبط الأول", fontSize = 20.sp, color = InkBlack, fontWeight = FontWeight.Medium)
        Text(
            reason ?: "استعادة اتقطعت في النص ومش قادر أكملها لوحدي.",
            fontSize = 13.sp,
            color = InkBlack.copy(alpha = 0.7f),
        )
        Text(
            "مفيش حاجة اتكتبت فوق بياناتك. جرّب تاني، ولو الرسالة رجعت تاني متفتحش التطبيق وكلّم حد يساعدك.",
            fontSize = 12.sp,
            color = InkBlack.copy(alpha = 0.55f),
        )
        PillButton("جرّب تاني") { onRetry() }
    }
}

package com.inkwell.notes.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

val Paper = Color(0xFFF4F1EA)
val PaperCard = Color(0xFFFBF9F4)
val InkBlack = Color(0xFF1F1F1A)
val InkLine = Color(0xFFD8D3C6)
val Accent = Color(0xFF8C6B4F)

@Composable
fun InkwellTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = InkBlack,
            onPrimary = PaperCard,
            secondary = Accent,
            background = Paper,
            onBackground = InkBlack,
            surface = PaperCard,
            onSurface = InkBlack,
            surfaceVariant = Paper,
            onSurfaceVariant = Color(0xFF5A5A52),
        ),
        typography = Typography(),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}

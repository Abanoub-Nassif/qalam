package com.inkwell.notes.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.R
import com.inkwell.notes.data.PaperStyle

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) InkBlack else InkBlack.copy(alpha = 0.06f)
    val fg = if (selected) PaperCard else InkBlack.copy(alpha = 0.75f)
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, color = fg)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = InkBlack.copy(alpha = 0.5f),
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp),
    )
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 26.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = InkBlack)
            if (subtitle != null) {
                Text(subtitle, fontSize = 12.sp, color = InkBlack.copy(alpha = 0.5f))
            }
        }
        actions()
    }
}

/** Paper rules behind the ink. Drawn behind the canvas, so erasing ink never removes the paper. */
@Composable
fun PaperBackground(style: PaperStyle, lineSpacing: Dp = 34.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().drawBehind {
            val step = lineSpacing.toPx()
            when (style) {
                PaperStyle.RULED -> {
                    var y = step
                    while (y < size.height) {
                        drawLine(InkLine.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                }
                PaperStyle.GRID -> {
                    var y = step
                    while (y < size.height) {
                        drawLine(InkLine.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                    var x = step
                    while (x < size.width) {
                        drawLine(InkLine.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                }
                PaperStyle.DOTTED -> {
                    var y = step
                    while (y < size.height) {
                        var x = step
                        while (x < size.width) {
                            drawCircle(InkLine.copy(alpha = 0.55f), radius = 1.2f, center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                }
                PaperStyle.BLANK -> Unit
            }
        },
    )
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 14.sp, color = InkBlack.copy(alpha = 0.5f))
    }
}

@Composable
fun PillButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) InkBlack else InkBlack.copy(alpha = 0.15f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, color = PaperCard)
    }
}

@Composable
fun TextLink(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 12.sp,
        color = InkBlack.copy(alpha = if (enabled) 0.6f else 0.25f),
        modifier = Modifier.clickable(enabled = enabled) { onClick() }.padding(6.dp),
    )
}

@Composable
fun CardBox(modifier: Modifier = Modifier, background: Color = PaperCard, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(background).padding(14.dp)) { content() }
}

@Composable
fun VSpace(space: Dp = 8.dp) {
    Column(Modifier.height(space)) {}
}


/** The ChatGPT-drawn ink icon set, shipped as transparent PNGs in res/drawable-nodpi. */
@Composable
fun InkIcon(name: String, size: Dp = 22.dp, tint: Color = InkBlack, alpha: Float = 0.85f, description: String? = null) {
    Image(
        painter = painterResource(iconRes(name)),
        contentDescription = description,
        modifier = Modifier.size(size),
        colorFilter = ColorFilter.tint(tint.copy(alpha = alpha)),
    )
}

fun iconRes(name: String): Int = when (name) {
    "notes" -> R.drawable.ic_ink_notes
    "mic" -> R.drawable.ic_ink_mic
    "sparkle" -> R.drawable.ic_ink_sparkle
    "calendar" -> R.drawable.ic_ink_calendar
    "book" -> R.drawable.ic_ink_book
    "settings" -> R.drawable.ic_ink_settings
    "nib" -> R.drawable.ic_ink_nib
    "marker" -> R.drawable.ic_ink_marker
    "eraser" -> R.drawable.ic_ink_eraser
    "lasso" -> R.drawable.ic_ink_lasso
    "undo" -> R.drawable.ic_ink_undo
    "redo" -> R.drawable.ic_ink_redo
    "page_add" -> R.drawable.ic_ink_page_add
    "pages" -> R.drawable.ic_ink_pages
    "title" -> R.drawable.ic_ink_title
    "share" -> R.drawable.ic_ink_share
    "pdf" -> R.drawable.ic_ink_pdf
    "word" -> R.drawable.ic_ink_word
    "bookmark" -> R.drawable.ic_ink_bookmark
    "search" -> R.drawable.ic_ink_search
    "highlight" -> R.drawable.ic_ink_highlight
    "note_bubble" -> R.drawable.ic_ink_note_bubble
    "play" -> R.drawable.ic_ink_play
    "pause" -> R.drawable.ic_ink_pause
    "check" -> R.drawable.ic_ink_check
    "star" -> R.drawable.ic_ink_star
    "trash" -> R.drawable.ic_ink_trash
    "people" -> R.drawable.ic_ink_people
    "clock" -> R.drawable.ic_ink_clock
    "send" -> R.drawable.ic_ink_send
    else -> R.drawable.ic_ink_notes
}

@Composable
fun ChipIcon(label: String, icon: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) InkBlack else InkBlack.copy(alpha = 0.06f)
    val fg = if (selected) PaperCard else InkBlack.copy(alpha = 0.75f)
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(icon, size = 18.dp, tint = fg, alpha = 1f)
        Box(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = fg)
    }
}

@Composable
fun PillIcon(label: String, icon: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) InkBlack else InkBlack.copy(alpha = 0.15f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(icon, size = 17.dp, tint = PaperCard, alpha = 1f)
        Box(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = PaperCard)
    }
}

@Composable
fun IconLink(icon: String, enabled: Boolean = true, label: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(icon, size = 19.dp, alpha = if (enabled) 0.75f else 0.25f)
        if (label != null) {
            Box(Modifier.width(4.dp))
            Text(label, fontSize = 12.sp, color = InkBlack.copy(alpha = if (enabled) 0.6f else 0.25f))
        }
    }
}

package com.inkwell.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkwell.notes.data.PaperStyle

private data class Template(val name: String, val paper: PaperStyle, val title: String)

private val TEMPLATES = listOf(
    Template("ورقة مسطرة", PaperStyle.RULED, "ملاحظة"),
    Template("مربعات", PaperStyle.GRID, "رسم أو مخطط"),
    Template("نقط", PaperStyle.DOTTED, "أفكار"),
    Template("فاضي", PaperStyle.BLANK, "ملاحظة حرة"),
    Template("اجتماع", PaperStyle.RULED, "اجتماع"),
    Template("محاضرة", PaperStyle.RULED, "محاضرة"),
    Template("قائمة مهام", PaperStyle.GRID, "مهام"),
    Template("يوميات", PaperStyle.RULED, "يوميات"),
)

@Composable
fun TemplatesScreen(state: AppState) {
    Column(Modifier.fillMaxSize().background(Paper)) {
        ScreenHeader(title = "قوالب", subtitle = "اختار قالب وابدأ")
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(TEMPLATES) { template ->
                Box(
                    Modifier.height(130.dp).clip(RoundedCornerShape(18.dp)).background(PaperCard)
                        .clickable {
                            val note = state.newNote(template.title)
                            note.paper = template.paper
                            state.saveNote(note)
                            state.screen = Screen.Editor(note.id)
                        },
                ) {
                    Column(Modifier.fillMaxSize().padding(14.dp)) {
                        Text(template.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkBlack)
                        Text(
                            when (template.paper) {
                                PaperStyle.RULED -> "خطوط أفقية"
                                PaperStyle.GRID -> "شبكة مربعات"
                                PaperStyle.DOTTED -> "نقط"
                                PaperStyle.BLANK -> "من غير خطوط"
                            },
                            fontSize = 11.sp, color = InkBlack.copy(alpha = 0.45f),
                        )
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                            Text("افتح", fontSize = 11.sp, color = InkBlack.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

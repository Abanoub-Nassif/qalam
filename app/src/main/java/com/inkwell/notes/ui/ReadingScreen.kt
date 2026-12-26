package com.inkwell.notes.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.readium.r2.shared.publication.Publication
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

private const val MAX_PAGE_PX = 2000f

@Composable
fun ReadingScreen(state: AppState) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf(0) }
    var index by remember { mutableStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var publication by remember { mutableStateOf<Publication?>(null) }
    var epubError by remember { mutableStateOf<String?>(null) }
    var fontSp by remember { mutableStateOf(state.settings.readingFontSp) }
    val scope = rememberCoroutineScope()

    fun renderPage(uri: Uri, page: Int) {
        // Rendering a page is heavy: it runs off the UI thread and the bitmap is capped so a big
        // PDF cannot allocate its way out of memory on a small phone.
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: return@runCatching null
                    PdfRenderer(fd).use { renderer ->
                        val count = renderer.pageCount
                        val safe = page.coerceIn(0, count - 1)
                        renderer.openPage(safe).use { p ->
                            val scale = minOf(2f, MAX_PAGE_PX.toFloat() / p.width.coerceAtLeast(1))
                            val bmp = Bitmap.createBitmap(
                                (p.width * scale).toInt().coerceAtLeast(1),
                                (p.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            )
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Triple(count, safe, bmp)
                        }
                    }
                }.getOrNull()
            }
            val (count, safe, bmp) = result ?: return@launch
            pages = count
            index = safe
            bitmap = bmp
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pdfUri = uri
            title = uri.lastPathSegment.orEmpty().substringAfterLast('/')
            text = null
            renderPage(uri, 0)
        }
    }
    val epubPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            title = uri.lastPathSegment.orEmpty().substringAfterLast('/')
            bitmap = null
            pages = 0
            text = null
            publication = null
            epubError = null
            scope.launch {
                Epub.open(context, uri)
                    .onSuccess { publication = it }
                    .onFailure {
                        epubError = it.message ?: "مش قادر أفتح الكتاب"
                        // Fall back to plain text rather than a dead screen.
                        text = runCatching { readEpubText(context, uri) }.getOrNull()
                    }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        ScreenHeader(
            title = "قراءة",
            subtitle = title.ifBlank { "افتح PDF أو ePub" },
            actions = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillIcon("PDF", "pdf") { pdfPicker.launch("application/pdf") }
                    PillIcon("ePub", "book") { epubPicker.launch("application/epub+zip") }
                }
            },
        )

        val bmp = bitmap
        val body = text
        val book = publication
        if (book != null) {
            Column(Modifier.fillMaxSize()) {
                EpubView(book, fontSp, Modifier.weight(1f).fillMaxWidth())
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextLink("أصغر", enabled = fontSp > 12) {
                        fontSp = (fontSp - 2).coerceAtLeast(12)
                        state.settings.readingFontSp = fontSp
                    }
                    Text("حجم الخط $fontSp", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f))
                    TextLink("أكبر", enabled = fontSp < 36) {
                        fontSp = (fontSp + 2).coerceAtMost(36)
                        state.settings.readingFontSp = fontSp
                    }
                }
            }
        } else if (bmp != null) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "صفحة", modifier = Modifier.fillMaxWidth())
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextLink("السابق", enabled = index > 0) {
                        val u = pdfUri
                        if (u != null && index > 0) renderPage(u, index - 1)
                    }
                    Text("${index + 1} / $pages", fontSize = 12.sp, color = InkBlack.copy(alpha = 0.6f))
                    TextLink("التالي", enabled = index < pages - 1) {
                        val u = pdfUri
                        if (u != null && index < pages - 1) renderPage(u, index + 1)
                    }
                }
            }
        } else if (body != null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
                Text(body, fontSize = fontSp.sp, color = InkBlack, lineHeight = (fontSp + 8).sp)
            }
        } else {
            EmptyState(epubError ?: "افتح ملف PDF أو ePub من فوق. حجم الخط من الإعدادات ($fontSp).")
        }
    }
}

/** ePub without a library: unzip the first chapter file and strip the markup. */
private fun readEpubText(context: Context, uri: Uri): String {
    val input = context.contentResolver.openInputStream(uri) ?: return "مش قادر أفتح الملف"
    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            val name = entry.name.lowercase()
            if (name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm")) {
                val raw = InputStreamReader(zip, Charsets.UTF_8).readText()
                val withoutTags = raw
                    .replace(Regex("(?s)<script.*?</script>"), " ")
                    .replace(Regex("(?s)<style.*?</style>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (withoutTags.length > 200) return withoutTags
            }
            entry = zip.nextEntry
        }
    }
    return "الملف ده مش ePub مفهوم أو فاضي."
}

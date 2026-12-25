package com.inkwell.notes.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.inkwell.notes.data.Note
import com.inkwell.notes.data.NotePage
import com.inkwell.notes.data.PaperStyle
import com.inkwell.notes.ink.InkTool
import java.io.File
import java.io.FileOutputStream

/** Exports a note as a PDF (one page per note page) and shares the file. */
object Export {

    private const val PAGE_W = 1240
    private const val PAGE_H = 1754

    fun exportPdf(context: Context, note: Note): File? = runCatching {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, safeName(note.title) + ".pdf")
        val doc = PdfDocument()
        note.pages.forEachIndexed { index, page ->
            val bitmap = renderPage(page, note.paper)
            val info = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
            val pdfPage = doc.startPage(info)
            pdfPage.canvas.drawBitmap(bitmap, null, Rect(0, 0, 595, 842), null)
            doc.finishPage(pdfPage)
            bitmap.recycle()
        }
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        file
    }.getOrNull()

    fun share(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (file.name.endsWith(".pdf")) "application/pdf" else "application/msword"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "شارك الملاحظة"))
    }

    private fun renderPage(page: NotePage, paper: PaperStyle): Bitmap {
        val bitmap = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.WHITE)
        val rule = Paint().apply { color = AndroidColor.parseColor("#D8D3C6"); strokeWidth = 1.4f }
        val step = 56f
        when (paper) {
            PaperStyle.RULED -> {
                var y = step
                while (y < PAGE_H) { canvas.drawLine(0f, y, PAGE_W.toFloat(), y, rule); y += step }
            }
            PaperStyle.GRID -> {
                var y = step
                while (y < PAGE_H) { canvas.drawLine(0f, y, PAGE_W.toFloat(), y, rule); y += step }
                var x = step
                while (x < PAGE_W) { canvas.drawLine(x, 0f, x, PAGE_H.toFloat(), rule); x += step }
            }
            PaperStyle.DOTTED -> {
                val dot = Paint().apply { color = AndroidColor.parseColor("#C9C3B4") }
                var y = step
                while (y < PAGE_H) {
                    var x = step
                    while (x < PAGE_W) { canvas.drawCircle(x, y, 2.2f, dot); x += step }
                    y += step
                }
            }
            PaperStyle.BLANK -> Unit
        }
        for (stroke in page.strokes) {
            val paint = Paint().apply {
                isAntiAlias = true
                style = Paint.Style.FILL
                color = stroke.color.toArgb()
                if (stroke.tool == InkTool.HIGHLIGHTER) alpha = 80
                if (stroke.tool == InkTool.ERASER) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            canvas.drawPath(stroke.outline().asAndroidPath(), paint)
        }
        return bitmap
    }

    fun safeName(title: String): String =
        title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "note" }.take(40)
}

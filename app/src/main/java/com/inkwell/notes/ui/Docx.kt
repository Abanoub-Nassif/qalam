package com.inkwell.notes.ui

import android.content.Context
import com.inkwell.notes.data.Note
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A real .docx writer: OOXML in a zip, one page per note page, each page embedded as an image so
 * the handwriting survives the trip into Word.
 */
object Docx {

    fun export(context: Context, note: Note): File? = runCatching {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, Export.safeName(note.title) + ".docx")

        val pages = note.pages.map { page ->
            val bitmap = Export.renderPage(page, note.paper)
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                bitmap.recycle()
                out.toByteArray()
            }
            bytes
        }

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.put("[Content_Types].xml", contentTypes(pages.size))
            zip.put("_rels/.rels", rootRels())
            zip.put("word/document.xml", document(note.title, pages.size))
            zip.put("word/_rels/document.xml.rels", documentRels(pages.size))
            pages.forEachIndexed { i, bytes ->
                zip.putNextEntry(ZipEntry("word/media/page${i + 1}.png"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        file
    }.getOrNull()

    private fun ZipOutputStream.put(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun contentTypes(pages: Int): String {
        val overrides = (1..pages).joinToString("") {
            """<Override PartName="/word/media/page$it.png" ContentType="image/png"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Default Extension="png" ContentType="image/png"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
$overrides
</Types>"""
    }

    private fun rootRels(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private fun documentRels(pages: Int): String {
        val rels = (1..pages).joinToString("") {
            """<Relationship Id="rId$it" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/page$it.png"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
$rels
</Relationships>"""
    }

    private fun document(title: String, pages: Int): String {
        val body = buildString {
            append("""<w:p><w:pPr><w:jc w:val="right"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val="32"/></w:rPr><w:t>""")
            append(escape(title))
            append("</w:t></w:r></w:p>")
            for (i in 1..pages) {
                val cx = 6_300_000
                val cy = 8_900_000
                append(
                    """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
                        """<wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$i" name="page$i"/>""" +
                        """<a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">""" +
                        """<a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                        """<pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                        """<pic:nvPicPr><pic:cNvPr id="$i" name="page$i.png"/><pic:cNvPicPr/></pic:nvPicPr>""" +
                        """<pic:blipFill><a:blip r:embed="rId$i"/>""" +
                        """<a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
                        """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>""" +
                        """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>""" +
                        """</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
                )
            }
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:body>
</w:document>"""
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}

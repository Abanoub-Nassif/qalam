package com.inkwell.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReaderStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun aBookmarkKeepsItsPageAndMarginNote() {
        val dir = tmp.newFolder("reader")
        val store = ReaderStore(dir)
        store.add(Bookmark(id = "b1", title = "كتاب", kind = "pdf", page = 12, note = "الفكرة المهمة"))

        val back = ReaderStore(dir).all().single()
        assertEquals("b1", back.id)
        assertEquals("كتاب", back.title)
        assertEquals(12, back.page)
        assertEquals("الفكرة المهمة", back.note)
    }

    @Test
    fun deletingABookmarkLeavesTheRest() {
        val dir = tmp.newFolder("reader2")
        val store = ReaderStore(dir)
        store.add(Bookmark(id = "b1", title = "أ", page = 1))
        store.add(Bookmark(id = "b2", title = "ب", page = 2))
        store.delete("b1")

        assertEquals(listOf("b2"), store.all().map { it.id })
    }

    @Test
    fun aBrokenFileReadsAsNoBookmarks() {
        val dir = tmp.newFolder("reader3")
        File(dir, "bookmarks.json").writeText("{not json")
        assertTrue(ReaderStore(dir).all().isEmpty())
    }

    @Test
    fun bookmarksTravelInABackup() {
        // The engine works on the app's whole files folder, where the reader folder sits beside
        // the notes, the recordings and the tasks.
        val device = tmp.newFolder("device")
        ReaderStore(File(device, "reader")).add(Bookmark(id = "b9", title = "كتاب", page = 3, note = "هامش"))

        val out = java.io.ByteArrayOutputStream()
        BackupEngine(device).exportTo(out)

        val other = tmp.newFolder("other-device")
        BackupEngine(other).restore(java.io.ByteArrayInputStream(out.toByteArray()))

        val restored = ReaderStore(File(other, "reader")).all().single()
        assertEquals("b9", restored.id)
        assertEquals("هامش", restored.note)
    }
}

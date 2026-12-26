package com.inkwell.notes.data

import androidx.compose.ui.graphics.Color
import com.inkwell.notes.ink.InkShape
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteCodecTest {

    private fun noteWith(vararg strokes: InkStroke): Note {
        val note = Note(id = "n1", title = "t", updatedAt = 5L)
        note.pages.first().strokes.addAll(strokes)
        return note
    }

    @Test
    fun aMovedStrokeKeepsItsShift() {
        val stroke = InkStroke(InkTool.PEN, Color(0xFF14140F), dx = 12.5f, dy = -3f)
        stroke.add(1f, 2f, 3f)
        stroke.add(10f, 20f, 3f)

        val back = NoteCodec.fromJson(NoteCodec.toJson(noteWith(stroke)))!!
        val restored = back.pages.first().strokes.first()

        assertEquals(12.5f, restored.dx, 0.01f)
        assertEquals(-3f, restored.dy, 0.01f)
        assertEquals(2, restored.points.size)
    }

    @Test
    fun aShapeKeepsItsKind() {
        val rect = InkStroke(InkTool.PEN, Color(0xFF14140F), shape = InkShape.RECT)
        rect.add(0f, 0f, 3f)
        rect.add(40f, 30f, 3f)

        val back = NoteCodec.fromJson(NoteCodec.toJson(noteWith(rect)))!!
        assertEquals(InkShape.RECT, back.pages.first().strokes.first().shape)
    }

    @Test
    fun aFreehandStrokeStaysFreehand() {
        val free = InkStroke(InkTool.PEN, Color(0xFF14140F))
        free.add(0f, 0f, 3f)
        free.add(9f, 9f, 3f)

        val back = NoteCodec.fromJson(NoteCodec.toJson(noteWith(free)))!!
        assertNull(back.pages.first().strokes.first().shape)
    }

    @Test
    fun typedTextKeepsItsPlaceAndWords() {
        val note = noteWith()
        note.pages.first().texts.add(NoteText(id = "x1", x = 40f, y = 70f, text = "بند أول", sizeSp = 16f))

        val back = NoteCodec.fromJson(NoteCodec.toJson(note))!!
        val text = back.pages.first().texts.single()

        assertEquals("x1", text.id)
        assertEquals(40f, text.x, 0.01f)
        assertEquals(70f, text.y, 0.01f)
        assertEquals("بند أول", text.text)
        assertEquals(16f, text.sizeSp, 0.01f)
    }

    @Test
    fun aPictureIsStoredAsANameNotAPath() {
        val note = noteWith()
        note.pages.first().images.add(NoteImage(id = "i1", x = 10f, y = 12f, width = 200f, height = 140f, file = "abc.png"))

        val back = NoteCodec.fromJson(NoteCodec.toJson(note))!!
        val image = back.pages.first().images.single()

        assertEquals("abc.png", image.file)
        assertEquals(200f, image.width, 0.01f)
        assertEquals(140f, image.height, 0.01f)
    }

    @Test
    fun anImagePathThatClimbsOutIsDropped() {
        val json = """{"id":"n1","pages":[{"id":"p1","strokes":[],"images":[{"id":"i1","file":"../../evil.png"}]}]}"""
        val back = NoteCodec.fromJson(json)!!
        assertTrue(back.pages.first().images.isEmpty())
    }

    @Test
    fun tagsAreStoredInOneSpelling() {
        val note = noteWith()
        Tags.add(note.tags, "  Meeting ")
        Tags.add(note.tags, "meeting")
        Tags.add(note.tags, "اجتماع")

        val back = NoteCodec.fromJson(NoteCodec.toJson(note))!!
        assertEquals(listOf("meeting", "اجتماع"), back.tags)
        assertTrue(back.tags.size == 2)
    }
}

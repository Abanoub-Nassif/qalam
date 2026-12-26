package com.inkwell.notes.data

import androidx.compose.ui.graphics.Color
import com.inkwell.notes.ink.InkShape
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import org.junit.Assert.assertEquals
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
        assertEquals(null, back.pages.first().strokes.first().shape)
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

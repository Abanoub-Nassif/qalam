package com.inkwell.notes.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InkHitTest {

    private fun loop(vararg xy: Float): List<Offset> =
        xy.toList().chunked(2).map { Offset(it[0], it[1]) }

    private val square = loop(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f)

    private fun stroke(vararg xy: Float, dx: Float = 0f, dy: Float = 0f): InkStroke {
        val s = InkStroke(InkTool.PEN, Color.Black, dx = dx, dy = dy)
        for (pair in xy.toList().chunked(2)) s.add(pair[0], pair[1], 2f)
        return s
    }

    @Test
    fun findsWhatIsInsideTheLoopAndIgnoresWhatIsNot() {
        val inside = stroke(10f, 10f, 20f, 12f)
        val outside = stroke(500f, 500f, 510f, 505f)
        assertEquals(listOf(inside), InkHit.strokesIn(listOf(inside, outside), square))
    }

    @Test
    fun aStrokeThatOnlyBrushesTheEdgeIsLeftAlone() {
        val mostlyOut = stroke(90f, 90f, 300f, 300f, 400f, 400f, 500f, 500f)
        assertTrue(InkHit.strokesIn(listOf(mostlyOut), square).isEmpty())
    }

    @Test
    fun aMovedStrokeIsFoundWhereItIsDrawnNow() {
        val moved = stroke(10f, 10f, 20f, 12f, dx = 400f, dy = 400f)
        assertTrue(InkHit.strokesIn(listOf(moved), square).isEmpty())
        val far = loop(380f, 380f, 460f, 380f, 460f, 460f, 380f, 460f)
        assertEquals(1, InkHit.strokesIn(listOf(moved), far).size)
    }

    @Test
    fun theSelectionBoxFollowsTheShift() {
        val moved = stroke(10f, 10f, 20f, 30f, dx = 100f, dy = 50f)
        val box = InkHit.bounds(listOf(moved))!!
        assertEquals(110f, box.left, 0.01f)
        assertEquals(60f, box.top, 0.01f)
        assertEquals(120f, box.right, 0.01f)
        assertEquals(80f, box.bottom, 0.01f)
    }

    @Test
    fun anEraserStrokeIsNeverSelected() {
        val eraser = InkStroke(InkTool.ERASER, Color.Black)
        eraser.add(10f, 10f, 4f)
        eraser.add(20f, 12f, 4f)
        assertTrue(InkHit.strokesIn(listOf(eraser), square).isEmpty())
    }

    @Test
    fun anEmptyLoopSelectsNothing() {
        assertFalse(InkHit.contains(emptyList(), 10f, 10f))
    }
}

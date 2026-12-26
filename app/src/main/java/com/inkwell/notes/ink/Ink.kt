package com.inkwell.notes.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.hypot

enum class InkTool { PEN, HIGHLIGHTER, ERASER, LASSO }

/** One sampled point of a stroke. Width is in canvas pixels. */
class InkPoint(val x: Float, val y: Float, val w: Float)

/**
 * A stroke as the user drew it: the raw samples plus the outline that gets painted.
 *
 * The outline is a single closed polygon (a ribbon) built from every sample, so a stroke is
 * painted in one fill. Painting each segment separately leaves visible gaps on devices that
 * deliver several samples per input event, which reads as dashed ink.
 */
class InkStroke(val tool: InkTool, val color: Color, var dx: Float = 0f, var dy: Float = 0f) {
    val points = ArrayList<InkPoint>(256)
    private var outline: Path? = null

    fun add(x: Float, y: Float, w: Float) {
        points.add(InkPoint(x, y, w))
        outline = null
    }

    fun outline(): Path {
        val cached = outline
        if (cached != null) return cached
        val built = buildRibbon(points)
        outline = built
        return built
    }

    companion object {
        fun buildRibbon(points: List<InkPoint>): Path {
            val path = Path()
            val n = points.size
            if (n == 0) return path
            if (n == 1) {
                val p = points[0]
                path.addOval(Rect(Offset(p.x, p.y), p.w * 0.5f))
                return path
            }
            val left = FloatArray(n * 2)
            val right = FloatArray(n * 2)
            for (i in 0 until n) {
                val p = points[i]
                val a = points[if (i == 0) 0 else i - 1]
                val b = points[if (i == n - 1) n - 1 else i + 1]
                var dx = b.x - a.x
                var dy = b.y - a.y
                val len = hypot(dx, dy)
                if (len < 0.0001f) {
                    dx = 1f
                    dy = 0f
                } else {
                    dx /= len
                    dy /= len
                }
                val nx = -dy
                val ny = dx
                val r = p.w * 0.5f
                left[i * 2] = p.x + nx * r
                left[i * 2 + 1] = p.y + ny * r
                right[i * 2] = p.x - nx * r
                right[i * 2 + 1] = p.y - ny * r
            }
            path.moveTo(left[0], left[1])
            for (i in 1 until n) path.lineTo(left[i * 2], left[i * 2 + 1])
            for (i in n - 1 downTo 0) path.lineTo(right[i * 2], right[i * 2 + 1])
            path.close()
            path.addOval(Rect(Offset(points[0].x, points[0].y), points[0].w * 0.5f))
            path.addOval(Rect(Offset(points[n - 1].x, points[n - 1].y), points[n - 1].w * 0.5f))
            return path
        }
    }
}

object InkWidths {
    /**
     * Pen width from pressure when the device reports it, otherwise from speed.
     * A phone that reports no pressure sends a constant 0.5, which the caller turns into null.
     */
    fun target(base: Float, pressure: Float?, speedPxPerMs: Float, tool: InkTool): Float {
        val press = if (pressure == null) 1f else 0.34f + 0.66f * pressure
        val fast = (1.28f - speedPxPerMs * 0.42f).coerceIn(0.52f, 1.15f)
        val factor = if (tool == InkTool.HIGHLIGHTER) 4.2f else 1f
        val min = if (tool == InkTool.HIGHLIGHTER) 8f else 1.2f
        return (base * press * fast * factor).coerceIn(min, base * 2.6f)
    }

    /** Smooth the width so jittery pressure or timestamps do not show up as beads in the ink. */
    fun smooth(previous: Float, target: Float): Float =
        if (previous <= 0f) target else previous + (target - previous) * 0.3f

    fun pressureOrNull(reported: Float): Float? =
        if (reported > 0f && abs(reported - 0.5f) > 0.001f) reported else null
}

/**
 * Lasso maths: which ink lies inside the loop the user drew, and where that ink sits on the page.
 * Everything is measured with the stroke's own shift applied, so a moved stroke is selected and
 * dragged where it is drawn.
 */
object InkHit {

    fun bounds(strokes: List<InkStroke>): Rect? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (stroke in strokes) {
            for (point in stroke.points) {
                val x = point.x + stroke.dx
                val y = point.y + stroke.dy
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        if (minX > maxX) return null
        return Rect(minX, minY, maxX, maxY)
    }

    /** Ray casting: odd crossings mean the point is inside the loop. */
    fun contains(loop: List<Offset>, x: Float, y: Float): Boolean {
        if (loop.size < 3) return false
        var inside = false
        var j = loop.size - 1
        for (i in loop.indices) {
            val a = loop[i]
            val b = loop[j]
            if ((a.y > y) != (b.y > y)) {
                val at = a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x)
                if (x < at) inside = !inside
            }
            j = i
        }
        return inside
    }

    /**
     * A stroke belongs to the selection when at least half of its samples fall inside the loop, so a
     * stroke that only brushes the edge is left alone.
     */
    fun strokesIn(strokes: List<InkStroke>, loop: List<Offset>): List<InkStroke> {
        val found = mutableListOf<InkStroke>()
        for (stroke in strokes) {
            if (stroke.tool == InkTool.ERASER || stroke.points.isEmpty()) continue
            var inside = 0
            for (point in stroke.points) {
                if (contains(loop, point.x + stroke.dx, point.y + stroke.dy)) inside++
            }
            if (inside > 0 && inside * 2 >= stroke.points.size) found.add(stroke)
        }
        return found
    }
}

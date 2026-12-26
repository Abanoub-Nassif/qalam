package com.inkwell.notes.ink

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.abs
import kotlin.math.hypot

enum class InkTool { PEN, HIGHLIGHTER, ERASER, LASSO }

/** A drawn shape is a stroke with two corners and a rule for turning them into an outline. */
enum class InkShape { LINE, RECT, OVAL }

/** One sampled point of a stroke. Width is in canvas pixels. */
class InkPoint(val x: Float, val y: Float, val w: Float)

/**
 * A stroke as the user drew it: the raw samples plus the outline that gets painted.
 *
 * The outline is a single closed polygon (a ribbon) built from every sample, so a stroke is
 * painted in one fill. Painting each segment separately leaves visible gaps on devices that
 * deliver several samples per input event, which reads as dashed ink.
 */
class InkStroke(
    val tool: InkTool,
    val color: Color,
    var dx: Float = 0f,
    var dy: Float = 0f,
    val shape: InkShape? = null,
) {
    val points = ArrayList<InkPoint>(256)
    private var outline: Path? = null

    fun add(x: Float, y: Float, w: Float) {
        points.add(InkPoint(x, y, w))
        outline = null
    }

    /** Moves the far corner of a shape while it is being drawn. */
    fun retarget(x: Float, y: Float, w: Float) {
        if (points.size > 1) points.removeAt(points.size - 1)
        points.add(InkPoint(x, y, w))
        outline = null
    }

    fun outline(): Path {
        val cached = outline
        if (cached != null) return cached
        val built = when (shape) {
            null -> Ribbon.ribbon(points)
            else -> buildShape(shape, points)
        }
        outline = built
        return built
    }

    companion object {
        /** Outlines with the pen's own width, so a shape looks like it was drawn with the same pen. */
        fun buildShape(shape: InkShape, points: List<InkPoint>): Path {
            val path = Path()
            if (points.isEmpty()) return path
            val a = points.first()
            val b = points.last()
            if (points.size == 1 || (a.x == b.x && a.y == b.y)) return Ribbon.ribbon(listOf(a))
            val width = ((a.w + b.w) * 0.5f).coerceAtLeast(1.2f)
            val left = minOf(a.x, b.x)
            val top = minOf(a.y, b.y)
            val right = maxOf(a.x, b.x)
            val bottom = maxOf(a.y, b.y)
            when (shape) {
                InkShape.LINE -> return Ribbon.ribbon(listOf(a, b))
                InkShape.RECT -> {
                    // Even-odd turns the inner rectangle into a hole, so the shape is an outline.
                    path.fillType = PathFillType.EvenOdd
                    path.addRect(Rect(left, top, right, bottom))
                    if (width * 2 < right - left && width * 2 < bottom - top) {
                        path.addRect(Rect(left + width, top + width, right - width, bottom - width))
                    }
                }
                InkShape.OVAL -> {
                    path.fillType = PathFillType.EvenOdd
                    path.addOval(Rect(left, top, right, bottom))
                    if (width * 2 < right - left && width * 2 < bottom - top) {
                        path.addOval(Rect(left + width, top + width, right - width, bottom - width))
                    }
                }
            }
            return path
        }
    }


    private object Ribbon {
        fun ribbon(points: List<InkPoint>): Path {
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
                // The brush has width, so a dot or a straight line still has a box to grab.
                val half = point.w * 0.5f
                val x = point.x + stroke.dx
                val y = point.y + stroke.dy
                if (x - half < minX) minX = x - half
                if (y - half < minY) minY = y - half
                if (x + half > maxX) maxX = x + half
                if (y + half > maxY) maxY = y + half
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
            val samples = samplesOf(stroke)
            if (samples.isEmpty()) continue
            var inside = 0
            for (point in samples) if (contains(loop, point.x, point.y)) inside++
            // A drawn shape is selected by touching any part of it; a freehand stroke needs most
            // of its samples inside, so brushing past it does not grab it.
            val needed = if (stroke.shape == null) (samples.size + 1) / 2 else 1
            if (inside >= needed) found.add(stroke)
        }
        return found
    }

    /**
     * Where a stroke actually draws. A freehand stroke is its samples; a shape is the outline
     * between its two corners, so a rectangle's edges count even though only its corners are stored.
     */
    fun samplesOf(stroke: InkStroke): List<Offset> {
        val shape = stroke.shape
        val raw = if (shape == null || stroke.points.size < 2) {
            stroke.points.map { Offset(it.x + stroke.dx, it.y + stroke.dy) }
        } else {
            val a = stroke.points.first()
            val b = stroke.points.last()
            val ax = a.x + stroke.dx
            val ay = a.y + stroke.dy
            val bx = b.x + stroke.dx
            val by = b.y + stroke.dy
            val out = mutableListOf<Offset>()
            fun lerp(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int) {
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    out.add(Offset(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
                }
            }
            when (shape) {
                InkShape.LINE -> lerp(ax, ay, bx, by, 8)
                InkShape.RECT -> {
                    lerp(ax, ay, bx, ay, 8)
                    lerp(bx, ay, bx, by, 8)
                    lerp(bx, by, ax, by, 8)
                    lerp(ax, by, ax, ay, 8)
                }
                InkShape.OVAL -> {
                    val cx = (ax + bx) / 2f
                    val cy = (ay + by) / 2f
                    val rx = kotlin.math.abs(bx - ax) / 2f
                    val ry = kotlin.math.abs(by - ay) / 2f
                    for (i in 0 until 24) {
                        val angle = (2.0 * Math.PI * i / 24.0)
                        out.add(Offset(cx + rx * kotlin.math.cos(angle).toFloat(), cy + ry * kotlin.math.sin(angle).toFloat()))
                    }
                }
            }
            out
        }
        return raw
    }
}

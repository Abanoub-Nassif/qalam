package com.inkwell.notes.ink

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot

/**
 * The writing surface.
 *
 * Every sample the system delivers is used, including the historical ones that arrive batched
 * inside a single pointer event. The live stroke is repainted from all of its samples, so the
 * ink never breaks apart however the device batches input.
 *
 * With [InkTool.LASSO] the surface stops writing: a loop selects the ink inside it, and dragging
 * inside that selection moves it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InkCanvas(
    strokes: List<InkStroke>,
    tool: InkTool,
    color: Color,
    baseWidth: Float,
    onStrokeDone: (InkStroke) -> Unit,
    penOnly: Boolean = false,
    shape: InkShape? = null,
    selection: List<InkStroke> = emptyList(),
    onSelectionChange: (List<InkStroke>) -> Unit = {},
    onSelectionMoved: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val live = remember { mutableStateOf<InkStroke?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val currentTool by rememberUpdatedState(tool)
    val currentColor by rememberUpdatedState(color)
    val currentWidth by rememberUpdatedState(baseWidth)
    val currentDone by rememberUpdatedState(onStrokeDone)
    val currentShape by rememberUpdatedState(shape)
    val currentSelection by rememberUpdatedState(selection)
    val currentSelected by rememberUpdatedState(onSelectionChange)
    val currentMoved by rememberUpdatedState(onSelectionMoved)
    val stylusDown = remember { mutableStateOf(false) }
    val currentPenOnly by rememberUpdatedState(penOnly)
    val lasso = remember { mutableStateOf<List<Offset>?>(null) }

    Canvas(
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downIsStylus = down.type == PointerType.Stylus
                        // Pen-only mode: nothing but a stylus writes, so a palm that lands first
                        // cannot leave a mark either.
                        if (currentPenOnly && !downIsStylus) {
                            down.consume()
                            continue
                        }
                        // Palm rejection: while the pen is down, a finger or palm contact is not ink.
                        if (!downIsStylus && stylusDown.value) {
                            down.consume()
                            continue
                        }
                        if (downIsStylus) stylusDown.value = true
                        down.consume()
                        val strokeTool = currentTool

                        if (strokeTool == InkTool.LASSO) {
                            // A touch that starts inside the current selection drags it; anywhere
                            // else draws a new loop.
                            val box = InkHit.bounds(currentSelection)
                            val dragging = box != null && box.contains(down.position)
                            val loop = if (dragging) null else mutableListOf(down.position)
                            if (loop != null) lasso.value = loop
                            var lastX = down.position.x
                            var lastY = down.position.y
                            var moved = false
                            val id = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == id } ?: break
                                if (dragging) {
                                    val stepX = change.position.x - lastX
                                    val stepY = change.position.y - lastY
                                    if (stepX != 0f || stepY != 0f) {
                                        for (stroke in currentSelection) {
                                            stroke.dx += stepX
                                            stroke.dy += stepY
                                        }
                                        moved = true
                                    }
                                    lastX = change.position.x
                                    lastY = change.position.y
                                } else {
                                    // Historical samples too, so a fast loop is not a few straight
                                    // segments that miss the ink it went round.
                                    for (h in change.historical) loop?.add(h.position)
                                    loop?.add(change.position)
                                    lasso.value = loop
                                }
                                change.consume()
                                version++
                                if (!change.pressed) break
                            }
                            if (dragging) {
                                if (moved) currentMoved()
                            } else {
                                val drawn = loop.orEmpty()
                                lasso.value = null
                                if (drawn.size > 2) currentSelected(InkHit.strokesIn(strokes, drawn))
                            }
                            if (downIsStylus) stylusDown.value = false
                            version++
                            continue
                        }

                        // A shape is drawn from one corner to the other, not as a ribbon.
                        val shapeKind = if (strokeTool == InkTool.PEN) currentShape else null
                        if (shapeKind != null) {
                            val drawn = InkStroke(strokeTool, currentColor, shape = shapeKind)
                            drawn.add(down.position.x, down.position.y, currentWidth)
                            live.value = drawn
                            version++
                            val shapeId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == shapeId } ?: break
                                drawn.retarget(change.position.x, change.position.y, currentWidth)
                                change.consume()
                                version++
                                if (!change.pressed) break
                            }
                            live.value = null
                            if (downIsStylus) stylusDown.value = false
                            if (drawn.points.size > 1) currentDone(drawn)
                            version++
                            continue
                        }

                        val stroke = InkStroke(strokeTool, currentColor)
                        var lastX = down.position.x
                        var lastY = down.position.y
                        var lastTime = down.uptimeMillis
                        var lastWidth = -1f

                        fun push(x: Float, y: Float, time: Long, pressure: Float?) {
                            val dt = (time - lastTime).coerceAtLeast(1L).toFloat()
                            val speed = hypot(x - lastX, y - lastY) / dt
                            val target = InkWidths.target(currentWidth, pressure, speed, strokeTool)
                            lastWidth = InkWidths.smooth(lastWidth, target)
                            lastX = x
                            lastY = y
                            lastTime = time
                            stroke.add(x, y, lastWidth)
                        }

                        push(down.position.x, down.position.y, down.uptimeMillis,
                            InkWidths.pressureOrNull(down.pressure))
                        live.value = stroke
                        version++

                        val id = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == id } ?: break
                            for (h in change.historical) {
                                push(h.position.x, h.position.y, h.uptimeMillis, pressureOf(change))
                            }
                            push(change.position.x, change.position.y, change.uptimeMillis, pressureOf(change))
                            change.consume()
                            version++
                            if (!change.pressed) break
                        }

                        live.value = null
                        if (downIsStylus) stylusDown.value = false
                        if (stroke.points.size > 1) currentDone(stroke)
                        version++
                    }
                }
            }
    ) {
        version // read so every new sample repaints
        for (s in strokes) paint(s)
        live.value?.let { paint(it) }
        if (currentSelection.isNotEmpty()) {
            InkHit.bounds(currentSelection)?.let { box ->
                drawRect(
                    color = Color(0xFF2B6CB0).copy(alpha = 0.85f),
                    topLeft = Offset(box.left - 6f, box.top - 6f),
                    size = androidx.compose.ui.geometry.Size(box.width + 12f, box.height + 12f),
                    style = Stroke(
                        width = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)),
                    ),
                )
            }
        }
        lasso.value?.let { points ->
            if (points.size > 1) {
                val path = Path()
                path.moveTo(points.first().x, points.first().y)
                for (point in points.drop(1)) path.lineTo(point.x, point.y)
                path.close()
                drawPath(
                    path,
                    Color(0xFF2B6CB0).copy(alpha = 0.9f),
                    style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))),
                )
            }
        }
    }
}

private fun pressureOf(change: PointerInputChange): Float? =
    InkWidths.pressureOrNull(change.pressure)

private fun DrawScope.paint(stroke: InkStroke) {
    val path = stroke.outline()
    translate(stroke.dx, stroke.dy) {
        when (stroke.tool) {
            InkTool.ERASER -> drawPath(path, Color.Black, blendMode = BlendMode.Clear)
            InkTool.HIGHLIGHTER -> drawPath(path, stroke.color.copy(alpha = 0.30f), blendMode = BlendMode.Multiply)
            InkTool.PEN -> drawPath(path, stroke.color)
            InkTool.LASSO -> Unit
        }
    }
}

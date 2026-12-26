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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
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
    modifier: Modifier = Modifier,
) {
    val live = remember { mutableStateOf<InkStroke?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val currentTool by rememberUpdatedState(tool)
    val currentColor by rememberUpdatedState(color)
    val currentWidth by rememberUpdatedState(baseWidth)
    val currentDone by rememberUpdatedState(onStrokeDone)
    val stylusDown = remember { mutableStateOf(false) }
    val currentPenOnly by rememberUpdatedState(penOnly)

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
    }
}

private fun pressureOf(change: PointerInputChange): Float? =
    InkWidths.pressureOrNull(change.pressure)

private fun DrawScope.paint(stroke: InkStroke) {
    val path = stroke.outline()
    when (stroke.tool) {
        InkTool.ERASER -> drawPath(path, Color.Black, blendMode = BlendMode.Clear)
        InkTool.HIGHLIGHTER -> drawPath(path, stroke.color.copy(alpha = 0.30f), blendMode = BlendMode.Multiply)
        InkTool.PEN -> drawPath(path, stroke.color)
    }
}

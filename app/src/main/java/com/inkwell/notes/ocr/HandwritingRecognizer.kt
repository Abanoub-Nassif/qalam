package com.inkwell.notes.ocr

import com.inkwell.notes.ink.InkStroke

/**
 * Handwriting to text.
 *
 * Kept behind an interface on purpose: recognising Arabic handwriting well on a low-end 32-bit
 * phone is unproven, so the engine can be swapped or removed without touching the editor.
 */
interface HandwritingRecognizer {
    suspend fun recognize(strokes: List<InkStroke>): RecognitionResult
}

sealed class RecognitionResult {
    data class Text(val value: String) : RecognitionResult()
    object Empty : RecognitionResult()
    data class Unavailable(val reason: String) : RecognitionResult()
}

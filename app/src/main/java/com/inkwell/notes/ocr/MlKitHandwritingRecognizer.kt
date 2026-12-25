package com.inkwell.notes.ocr

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.inkwell.notes.ink.InkStroke
import com.inkwell.notes.ink.InkTool
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Google ML Kit digital ink. Closed source (see README). The model is downloaded once and then
 * works offline.
 */
class MlKitHandwritingRecognizer : HandwritingRecognizer {

    private var client: DigitalInkRecognizer? = null
    private var readyModel: DigitalInkRecognitionModel? = null

    override suspend fun recognize(strokes: List<InkStroke>): RecognitionResult {
        val ink = buildInk(strokes) ?: return RecognitionResult.Empty
        val recognizer = try {
            ensureReady()
        } catch (t: Throwable) {
            return RecognitionResult.Unavailable(t.message ?: "التعرف على الكتابة مش متاح على الجهاز ده")
        } ?: return RecognitionResult.Unavailable("موديل التعرف على الكتابة مش اتحمّل")

        return suspendCancellableCoroutine { cont ->
            recognizer.recognize(ink)
                .addOnSuccessListener { result ->
                    val text = result.candidates.firstOrNull()?.text
                    cont.resume(if (text.isNullOrBlank()) RecognitionResult.Empty else RecognitionResult.Text(text))
                }
                .addOnFailureListener { e ->
                    cont.resume(RecognitionResult.Unavailable(e.message ?: "فشل التعرف"))
                }
        }
    }

    private fun buildInk(strokes: List<InkStroke>): Ink? {
        val builder = Ink.builder()
        var added = 0
        for (stroke in strokes) {
            if (stroke.tool == InkTool.ERASER) continue
            if (stroke.points.size < 2) continue
            val sb = Ink.Stroke.builder()
            for (p in stroke.points) sb.addPoint(Ink.Point.create(p.x, p.y))
            builder.addStroke(sb.build())
            added++
        }
        return if (added == 0) null else builder.build()
    }

    private suspend fun ensureReady(): DigitalInkRecognizer? {
        client?.let { if (readyModel != null) return it }
        var lastError: Throwable? = null
        for (tag in CANDIDATE_TAGS) {
            try {
                val identifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)
                    ?: throw IllegalArgumentException("no handwriting model for $tag")
                val model = DigitalInkRecognitionModel.builder(identifier).build()
                val manager = RemoteModelManager.getInstance()
                val downloaded = manager.isModelDownloaded(model).awaitTask()
                if (!downloaded) {
                    manager.download(model, DownloadConditions.Builder().build()).awaitTask()
                }
                val created = DigitalInkRecognition.getClient(
                    DigitalInkRecognizerOptions.builder(model).build()
                )
                client = created
                readyModel = model
                return created
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("مفيش موديل عربي متاح")
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value -> cont.resume(value) }
        addOnFailureListener { e -> cont.resumeWithException(e) }
    }

    companion object {
        /**
         * Arabic handwriting model tags, tried in order. The exact tag is the one part of this
         * integration that is easy to get wrong, so the first one that resolves wins. Confirm on a
         * real device and drop the extras afterwards.
         */
        val CANDIDATE_TAGS = listOf("ar-Arab", "ar", "ar-EG")
    }
}

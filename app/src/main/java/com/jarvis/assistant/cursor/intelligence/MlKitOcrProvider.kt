package com.jarvis.assistant.cursor.intelligence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrRecognitionResult(
    val fullText: String,
    val blocks: List<OcrTargetCandidate>,
    val lineCount: Int,
    val hasDevanagari: Boolean,
)

/**
 * Real on-device Akshar Pahachan (Devanagari Hindi + English Latin OCR) powered by ML Kit.
 * Works completely offline with zero network calls or storage permissions (uses PickVisualMedia / Bitmap).
 */
class MlKitOcrProvider : OcrFallbackProvider {

    private val recognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    override val availability: OcrAvailability = OcrAvailability.AVAILABLE
    override val providerName: String = "ML Kit Devanagari + Latin OCR (On-Device)"

    override fun detectTargets(query: String, viewportWidth: Int, viewportHeight: Int): List<OcrTargetCandidate> {
        // Synchronous accessibility fallback expects pre-captured frame; async flows call recognizeBitmap().
        return emptyList()
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): OcrRecognitionResult =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    cont.resume(mapResult(visionText))
                }
                .addOnFailureListener { exc ->
                    cont.resumeWithException(exc)
                }
        }

    suspend fun recognizeUri(context: Context, uri: Uri): OcrRecognitionResult {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected image.")
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, boundsOpts)
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > 2048 || boundsOpts.outHeight / sampleSize > 2048) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts)
            ?: error("Invalid image file.")
        return try {
            recognizeBitmap(bmp)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun mapResult(visionText: Text): OcrRecognitionResult {
        val blocks = mutableListOf<OcrTargetCandidate>()
        var lines = 0
        for (block in visionText.textBlocks) {
            lines += block.lines.size
            val box = block.boundingBox ?: Rect()
            val cleaned = block.text.trim()
            if (cleaned.isNotEmpty()) {
                blocks.add(
                    OcrTargetCandidate(
                        text = cleaned,
                        bounds = box,
                        confidence = 0.9f,
                    ),
                )
            }
        }
        val full = visionText.text.trim()
        val hasDeva = full.any { it.code in 0x0900..0x097F }
        return OcrRecognitionResult(
            fullText = full,
            blocks = blocks,
            lineCount = lines,
            hasDevanagari = hasDeva,
        )
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}

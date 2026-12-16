package com.obfusc8.app

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Offline, on-device candidate detection. Results are suggestions only:
 * OCR and face detection are imperfect and every region must be reviewed.
 * Recognized text is never retained in the returned result.
 */
data class AiDetectedRegion(
    val bounds: Rect,
    val category: String
)

object OnDeviceAiScanner {
    private val emailPattern = Regex("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}")
    private val phonePattern = Regex("(?<![A-Za-z0-9])(?:\\+?\\d[\\d .()/-]{5,}\\d)(?![A-Za-z0-9])")
    private val idLabelPattern = Regex(
        "(?i)\\b(passport|national\\s*id|identity\\s*number|nin|ssn|social\\s*security|driver'?s?\\s*licen[cs]e|account\\s*number|tax\\s*id)\\b"
    )

    suspend fun scan(bitmap: Bitmap): List<AiDetectedRegion> {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0)
        require(bitmap.width.toLong() * bitmap.height <= 25_000_000L) {
            "Image exceeds the 25-megapixel AI scan limit"
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        val results = mutableListOf<AiDetectedRegion>()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .build()
        )
        try {
            val text = recognizer.process(image).awaitResult()
            for (block in text.textBlocks) {
                for (line in block.lines) {
                    val value = line.text
                    val category = when {
                        emailPattern.containsMatchIn(value) -> "Email"
                        phonePattern.containsMatchIn(value) -> "Phone"
                        idLabelPattern.containsMatchIn(value) -> "Possible ID"
                        else -> null
                    }
                    val bounds = line.boundingBox
                    if (category != null && bounds != null) {
                        clamp(bounds, bitmap.width, bitmap.height)?.let {
                            results += AiDetectedRegion(it, category)
                        }
                    }
                }
            }
            val faces = detector.process(image).awaitResult()
            for (face in faces) {
                clamp(Rect(face.boundingBox), bitmap.width, bitmap.height)?.let {
                    results += AiDetectedRegion(it, "Face")
                }
            }
            return deduplicate(results)
        } finally {
            recognizer.close()
            detector.close()
        }
    }

    private fun clamp(rect: Rect, width: Int, height: Int): Rect? {
        val safe = Rect(
            rect.left.coerceIn(0, width),
            rect.top.coerceIn(0, height),
            rect.right.coerceIn(0, width),
            rect.bottom.coerceIn(0, height)
        )
        return safe.takeIf { it.width() >= 2 && it.height() >= 2 }
    }

    private fun deduplicate(regions: List<AiDetectedRegion>): List<AiDetectedRegion> {
        val unique = mutableListOf<AiDetectedRegion>()
        for (candidate in regions) {
            val duplicate = unique.any { existing ->
                existing.category == candidate.category &&
                    Rect.intersects(existing.bounds, candidate.bounds) &&
                    (existing.bounds.width() * existing.bounds.height()).toLong() *
                    (candidate.bounds.width() * candidate.bounds.height()).toLong() > 0L
            }
            if (!duplicate) unique += candidate
        }
        return unique.sortedWith(compareBy<AiDetectedRegion> { it.bounds.top }.thenBy { it.bounds.left }).take(100)
    }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { result ->
                if (continuation.isActive) continuation.resume(result)
            }
            addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
            addOnCanceledListener {
                continuation.cancel()
            }
        }
}

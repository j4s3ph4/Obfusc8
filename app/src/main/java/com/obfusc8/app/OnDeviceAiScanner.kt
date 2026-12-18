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
import kotlin.math.ceil

/**
 * Offline candidate detection. A small analysis copy limits CPU and memory use
 * on entry-level devices. Coordinates are mapped back to the original bitmap.
 * Results are suggestions only and every region must be reviewed.
 */
data class AiDetectedRegion(
    val bounds: Rect,
    val category: String
)

object OnDeviceAiScanner {
    private const val MAX_ANALYSIS_EDGE = 1600
    private val MAX_SOURCE_PIXELS = BuildConfig.MAX_DECODED_PIXELS

    private val emailPattern = Regex("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}")
    private val phonePattern = Regex("(?<![A-Za-z0-9])(?:\\+?\\d[\\d .()/-]{5,}\\d)(?![A-Za-z0-9])")
    private val idLabelPattern = Regex(
        "(?i)\\b(passport|national\\s*id|identity\\s*number|nin|ssn|social\\s*security|driver'?s?\\s*licen[cs]e|account\\s*number|tax\\s*id)\\b"
    )

    suspend fun scan(bitmap: Bitmap): List<AiDetectedRegion> {
        require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0)
        require(bitmap.width.toLong() * bitmap.height <= MAX_SOURCE_PIXELS) {
            "Image exceeds the configured processing limit"
        }

        val scale = minOf(1f, MAX_ANALYSIS_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height))
        val analysisBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap

        val xScale = bitmap.width.toFloat() / analysisBitmap.width
        val yScale = bitmap.height.toFloat() / analysisBitmap.height
        val image = InputImage.fromBitmap(analysisBitmap, 0)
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
                        mapToSource(bounds, xScale, yScale, bitmap.width, bitmap.height)?.let {
                            results += AiDetectedRegion(it, category)
                        }
                    }
                }
            }
            val faces = detector.process(image).awaitResult()
            for (face in faces) {
                mapToSource(face.boundingBox, xScale, yScale, bitmap.width, bitmap.height)?.let {
                    results += AiDetectedRegion(it, "Face")
                }
            }
            return deduplicate(results)
        } finally {
            recognizer.close()
            detector.close()
            if (analysisBitmap !== bitmap && !analysisBitmap.isRecycled) analysisBitmap.recycle()
        }
    }

    private fun mapToSource(
        rect: Rect,
        xScale: Float,
        yScale: Float,
        width: Int,
        height: Int
    ): Rect? {
        val mapped = Rect(
            kotlin.math.floor(rect.left * xScale).toInt(),
            kotlin.math.floor(rect.top * yScale).toInt(),
            ceil(rect.right * xScale).toInt(),
            ceil(rect.bottom * yScale).toInt()
        )
        return clamp(mapped, width, height)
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
                    Rect.intersects(existing.bounds, candidate.bounds)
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

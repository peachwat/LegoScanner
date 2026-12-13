package com.example.legoscanner.data

import android.graphics.Bitmap
import android.os.SystemClock
import com.example.legoscanner.Config
import com.example.legoscanner.util.ColorMatcher
import com.example.legoscanner.util.DuplicateFilter

/**
 * Łączy wynik modelu (dowolnego – chmurowego lub lokalnego) z inwentarzem zestawu:
 * odrzuca klasy spoza zestawu i niepewne detekcje, a kolor dobiera algorytmem ColorMatcher.
 */
class DetectionRepository {

    suspend fun detect(
        detector: Detector,
        imageBase64: String,
        photo: Bitmap,
        setParts: List<PartRow>
    ): ScanResult {
        val started = SystemClock.elapsedRealtime()
        val raw = detector.detect(photo, imageBase64)
        val elapsedMs = SystemClock.elapsedRealtime() - started

        val sourceWidth = raw.imageWidth
        val sourceHeight = raw.imageHeight
        val toBitmapX = photo.width.toFloat() / sourceWidth
        val toBitmapY = photo.height.toFloat() / sourceHeight

        val partsByNumber = setParts.groupBy { it.partNum }
        val detections = mutableListOf<Detection>()
        val rejected = mutableListOf<RejectedDetection>()

        // Jedna ramka na klocek – usuwamy duplikaty niezależnie od modelu i klasy.
        // Usunięte ramki zapisujemy jako odrzucone (powód: duplikat), żeby dało się je sprawdzić.
        val split = DuplicateFilter.split(raw.predictions)
        val predictions = split.kept

        fun Prediction.toBox() = BoundingBox(x, y, width, height)

        split.removed.forEach { (duplicate, keeper) ->
            rejected += RejectedDetection(
                id = rejected.size,
                className = duplicate.className,
                partNum = ClassMapping.toPartNum(duplicate.className),
                confidence = duplicate.confidence,
                box = duplicate.toBox(),
                reason = RejectionReason.DUPLICATE,
                duplicateOfClass = keeper.className
            )
        }

        predictions.forEachIndexed { index, prediction ->
            val partNum = ClassMapping.toPartNum(prediction.className)
            val candidates = partsByNumber[partNum].orEmpty()

            if (prediction.confidence < MIN_CONFIDENCE) {
                rejected += RejectedDetection(
                    id = rejected.size,
                    className = prediction.className,
                    partNum = partNum,
                    confidence = prediction.confidence,
                    box = prediction.toBox(),
                    reason = RejectionReason.BELOW_THRESHOLD
                )
                return@forEachIndexed
            }

            if (candidates.isEmpty()) {
                rejected += RejectedDetection(
                    id = rejected.size,
                    className = prediction.className,
                    partNum = partNum,
                    confidence = prediction.confidence,
                    box = prediction.toBox(),
                    reason = RejectionReason.NOT_IN_SET
                )
                return@forEachIndexed
            }

            val box = prediction.toBox()

            val sampledColor = ColorMatcher.dominantColor(
                photo,
                box.left * toBitmapX,
                box.top * toBitmapY,
                box.width * toBitmapX,
                box.height * toBitmapY
            )

            val match = ColorMatcher.nearest(candidates, sampledColor) { it.colorRgb }
                ?: return@forEachIndexed

            val certainShape = prediction.confidence >= Config.CONFIDENCE_ACCEPT
            val certainColor = !match.ambiguous

            detections += Detection(
                id = index,
                partNum = partNum,
                className = prediction.className,
                confidence = prediction.confidence,
                box = box,
                matchedPart = match.value,
                sampledColor = sampledColor,
                colorAmbiguous = match.ambiguous,
                colorCandidates = candidates.size,
                originalPart = match.value,
                status = if (certainShape && certainColor) {
                    DetectionStatus.AUTO_ACCEPTED
                } else {
                    DetectionStatus.NEEDS_REVIEW
                }
            )
        }

        return ScanResult(
            detections = detections.sortedByDescending { it.confidence },
            rejected = rejected,
            imageWidth = sourceWidth,
            imageHeight = sourceHeight,
            modelName = detector.displayName,
            inferenceMs = elapsedMs
        )
    }

    private companion object {
        const val MIN_CONFIDENCE = 0.30f
    }
}

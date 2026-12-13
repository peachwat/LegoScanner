package com.example.legoscanner.data

import com.google.gson.annotations.SerializedName

data class DetectionResponse(
    val predictions: List<Prediction> = emptyList(),
    val image: ImageSize?
)

data class Prediction(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val confidence: Float,
    @SerializedName("class") val className: String
)

data class ImageSize(
    val width: Int,
    val height: Int
)

data class BoundingBox(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float
) {
    val left: Float get() = centerX - width / 2
    val top: Float get() = centerY - height / 2
}

data class Detection(
    val id: Int,
    val partNum: String,
    val className: String,
    val confidence: Float,
    val box: BoundingBox,
    val matchedPart: PartRow,
    val sampledColor: Int,
    val colorAmbiguous: Boolean,
    val colorCandidates: Int,
    val status: DetectionStatus,
    /**
     * Pierwotny wynik systemu (część i kolor) zapamiętany przed jakąkolwiek zmianą
     * użytkownika. Null dla klocków dodanych ręcznie i przywróconych z odrzuconych.
     */
    val originalPart: PartRow? = null,
    /** Id odrzuconego wykrycia, z którego przywrócono ten klocek (status RESTORED). */
    val restoredFromRejectedId: Int? = null
)

enum class DetectionStatus {
    AUTO_ACCEPTED,
    NEEDS_REVIEW,
    CONFIRMED,
    CORRECTED,
    DISMISSED,
    /** Klocek pominięty przez model i zaznaczony ręcznie przez użytkownika. */
    MANUAL,
    /** Klocek odrzucony automatycznie, który użytkownik uznał za błędnie odrzucony i przywrócił. */
    RESTORED
}

/** Wykrycie odrzucone automatycznie – zapamiętane razem z ramką, żeby dało się sprawdzić decyzję. */
data class RejectedDetection(
    val id: Int,
    val className: String,
    val partNum: String,
    val confidence: Float,
    val box: BoundingBox,
    val reason: RejectionReason,
    /** Dla duplikatu: klasa ramki, która została zachowana. */
    val duplicateOfClass: String? = null,
    /** Ocena użytkownika: null = nie sprawdzono. */
    val verdict: RejectionVerdict? = null
)

enum class RejectionReason {
    BELOW_THRESHOLD,
    NOT_IN_SET,
    DUPLICATE
}

enum class RejectionVerdict {
    /** Odrzucenie słuszne. */
    CORRECT,
    /** Odrzucenie błędne – na zdjęciu był klocek z zestawu. */
    WRONG
}

data class ScanResult(
    val detections: List<Detection>,
    val rejected: List<RejectedDetection>,
    val imageWidth: Int,
    val imageHeight: Int,
    /** Nazwa modelu, który wykonał rozpoznanie. */
    val modelName: String = "",
    /** Czas rozpoznania w ms (dla chmury razem z wysłaniem zdjęcia). */
    val inferenceMs: Long = 0,
    /** Nazwa pliku zdjęcia (z galerii) albo nazwa nadana zdjęciu z aparatu. */
    val photoName: String = "",
    /** true, jeśli lista elementów zestawu pochodziła z pamięci telefonu. */
    val setFromCache: Boolean = false,
    /** Użytkownik potwierdził, że sprawdził wszystkie wykrycia i odrzucenia na tym zdjęciu. */
    val verified: Boolean = false,
    /** Liczba klocków faktycznie leżących na zdjęciu, podana przez użytkownika. */
    val bricksOnPhoto: Int? = null
) {
    val accepted: List<Detection>
        get() = detections.filter { it.status != DetectionStatus.DISMISSED }

    val needingReview: List<Detection>
        get() = detections.filter { it.status == DetectionStatus.NEEDS_REVIEW }
}

package com.example.legoscanner.data

data class ScanRecord(
    val id: Long,
    val setNum: String,
    val timestamp: Long,
    val entries: List<ScanEntry>,
    val rejectedNotInSet: Int,
    val rejectedLowConfidence: Int,
    /** Model użyty do skanu (null w starszych zapisach). */
    val model: String? = null,
    /** Czas rozpoznania w ms. */
    val inferenceMs: Long = 0
) {
    /** Liczba wykryć modelu (bez klocków dodanych ręcznie). */
    val detected: Int get() = entries.count { it.status != DetectionStatus.MANUAL.name }

    val autoAccepted: Int get() = entries.count { it.status == DetectionStatus.AUTO_ACCEPTED.name }
    val confirmed: Int get() = entries.count { it.status == DetectionStatus.CONFIRMED.name }
    val corrected: Int get() = entries.count { it.status == DetectionStatus.CORRECTED.name }
    val dismissed: Int get() = entries.count { it.status == DetectionStatus.DISMISSED.name }
    val pending: Int get() = entries.count { it.status == DetectionStatus.NEEDS_REVIEW.name }

    /** Klocki, których model nie zauważył (false negatives) – dodane ręcznie. */
    val missedByModel: Int get() = entries.count { it.status == DetectionStatus.MANUAL.name }

    val counted: Int get() = autoAccepted + confirmed + corrected + missedByModel

    val averageConfidence: Float
        get() = entries.filter { it.status != DetectionStatus.MANUAL.name }
            .map { it.confidence }
            .takeIf { it.isNotEmpty() }
            ?.average()?.toFloat() ?: 0f

    /** Ile razy model się pomylił — użytkownik musiał poprawić lub odrzucić wynik. */
    val modelErrors: Int get() = corrected + dismissed
}

data class ScanEntry(
    val partNum: String,
    val partName: String,
    val colorName: String,
    val confidence: Float,
    val colorAmbiguous: Boolean,
    val status: String,
    val correctedToPartNum: String? = null,
    val correctedToColorName: String? = null
)

package com.example.legoscanner.data

import android.graphics.Bitmap

/** Wynik surowej detekcji – przed dopasowaniem do zestawu i kolorów. */
data class RawDetections(
    val predictions: List<Prediction>,
    /** Rozmiar obrazu, w którego układzie współrzędnych są ramki. */
    val imageWidth: Int,
    val imageHeight: Int
)

/** Wspólny interfejs modeli rozpoznawania: chmurowego (Roboflow) i lokalnego (TFLite). */
interface Detector {
    /** Krótka nazwa modelu do wyświetlenia i historii, np. "RF-DETR (chmura)". */
    val displayName: String

    suspend fun detect(photo: Bitmap, imageBase64: String): RawDetections
}

/** Wybór modelu zapisywany w ustawieniach aplikacji. */
enum class ModelChoice {
    CLOUD,
    OFFLINE
}

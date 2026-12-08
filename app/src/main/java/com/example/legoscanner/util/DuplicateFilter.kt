package com.example.legoscanner.util

import com.example.legoscanner.data.Prediction
import kotlin.math.max
import kotlin.math.min

/**
 * Usuwa podwójne ramki wokół tego samego klocka (class-agnostic NMS).
 *
 * Modele czasem zaznaczają jeden klocek kilka razy – zwykle z różnymi klasami
 * (np. 3023 i 3623), których zwykłe NMS (liczone osobno dla każdej klasy) nie usuwa.
 * Zostawiamy ramkę o najwyższej pewności, a odrzucamy pozostałe, jeśli:
 *  - nachodzą na nią w dużym stopniu (IoU > [IOU_THRESHOLD]) albo
 *  - leżą prawie całe wewnątrz niej lub ją zawierają (pokrycie mniejszej > [CONTAINMENT_THRESHOLD]).
 */
object DuplicateFilter {

    const val IOU_THRESHOLD = 0.5f
    const val CONTAINMENT_THRESHOLD = 0.8f

    fun apply(predictions: List<Prediction>): List<Prediction> {
        val kept = ArrayList<Prediction>()
        predictions.sortedByDescending { it.confidence }.forEach { candidate ->
            if (kept.none { isDuplicate(it, candidate) }) kept += candidate
        }
        return kept
    }

    private fun isDuplicate(a: Prediction, b: Prediction): Boolean {
        val ax1 = a.x - a.width / 2; val ay1 = a.y - a.height / 2
        val ax2 = a.x + a.width / 2; val ay2 = a.y + a.height / 2
        val bx1 = b.x - b.width / 2; val by1 = b.y - b.height / 2
        val bx2 = b.x + b.width / 2; val by2 = b.y + b.height / 2

        val iw = max(0f, min(ax2, bx2) - max(ax1, bx1))
        val ih = max(0f, min(ay2, by2) - max(ay1, by1))
        val inter = iw * ih
        if (inter <= 0f) return false

        val areaA = a.width * a.height
        val areaB = b.width * b.height
        val iou = inter / (areaA + areaB - inter)
        val containment = inter / min(areaA, areaB)

        return iou > IOU_THRESHOLD || containment > CONTAINMENT_THRESHOLD
    }
}

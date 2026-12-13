package com.example.legoscanner.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.example.legoscanner.Config
import com.google.android.material.color.MaterialColors
import com.example.legoscanner.data.Detection
import com.example.legoscanner.data.DetectionStatus
import com.example.legoscanner.data.RejectedDetection
import com.example.legoscanner.data.RejectionVerdict
import kotlin.math.min

class DetectionOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var detections: List<Detection> = emptyList()
    private var sourceWidth = 0
    private var sourceHeight = 0

    /** Aktualne powiększenie zdjęcia; ramki i podpisy zmniejszamy o tyle, żeby na ekranie miały stały rozmiar. */
    private var zoom = 1f

    private val boxRect = RectF()
    private val labelRect = RectF()

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9f
        color = Color.parseColor("#CC000000")
    }

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val labelBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        isFakeBoldText = true
    }

    /** Wykrycia odrzucone automatycznie – rysowane zamiast zwykłych w trybie przeglądu odrzuconych. */
    private var rejectedItems: List<RejectedDetection> = emptyList()
    private var rejectedMode = false
    private var highlightedRejectedId: Int? = null

    private val dashedBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    fun setRejected(items: List<RejectedDetection>, enabled: Boolean) {
        rejectedItems = items
        rejectedMode = enabled
        invalidate()
    }

    fun setHighlightedRejected(id: Int?) {
        if (id == highlightedRejectedId) return
        highlightedRejectedId = id
        invalidate()
    }

    fun setDetections(items: List<Detection>, imageWidth: Int, imageHeight: Int) {
        detections = items
        sourceWidth = imageWidth
        sourceHeight = imageHeight
        invalidate()
    }

    /** Ramki klocków dodanych ręcznie mają kolor główny palety aplikacji. */
    private val manualColor =
        MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary, Color.MAGENTA)

    /** Id klocka wyróżnionego na niebiesko (wybranego na liście), null = brak. */
    private var highlightedId: Int? = null

    fun setHighlighted(id: Int?) {
        if (id == highlightedId) return
        highlightedId = id
        invalidate()
    }

    /**
     * Przelicza prostokąt z układu tego widoku na współrzędne obrazu źródłowego
     * (tego samego, w którym są ramki z modelu). Null, jeśli prostokąt leży poza zdjęciem.
     */
    fun viewToSource(rect: RectF): RectF? {
        if (sourceWidth == 0 || sourceHeight == 0 || width == 0 || height == 0) return null
        val scale = min(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f
        val result = RectF(
            ((rect.left - offsetX) / scale).coerceIn(0f, sourceWidth.toFloat()),
            ((rect.top - offsetY) / scale).coerceIn(0f, sourceHeight.toFloat()),
            ((rect.right - offsetX) / scale).coerceIn(0f, sourceWidth.toFloat()),
            ((rect.bottom - offsetY) / scale).coerceIn(0f, sourceHeight.toFloat())
        )
        return result.takeIf { it.width() > 1f && it.height() > 1f }
    }

    /** Prostokąt ramki [box] (współrzędne obrazu źródłowego) w układzie tego widoku. */
    fun sourceToView(box: com.example.legoscanner.data.BoundingBox): RectF? {
        if (sourceWidth == 0 || sourceHeight == 0 || width == 0 || height == 0) return null
        val scale = min(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f
        return RectF(
            offsetX + box.left * scale,
            offsetY + box.top * scale,
            offsetX + (box.left + box.width) * scale,
            offsetY + (box.top + box.height) * scale
        )
    }

        fun setZoom(value: Float) {
        if (value == zoom) return
        zoom = value
        invalidate()
    }

    fun clear() {
        detections = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sourceWidth == 0 || sourceHeight == 0) return
        if (rejectedMode) {
            drawRejected(canvas)
            return
        }
        if (detections.isEmpty()) return

        val scale = min(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f

        val z = zoom.coerceAtLeast(1f)
        outlinePaint.strokeWidth = OUTLINE_WIDTH / z
        boxPaint.strokeWidth = BOX_WIDTH / z
        labelText.textSize = TEXT_SIZE / z
        val corner = 6f / z

        // Wyróżniony klocek rysujemy na końcu, żeby był na wierzchu.
        val ordered = detections.sortedBy { it.id == highlightedId }

        ordered.forEach { detection ->
            val highlighted = detection.id == highlightedId
            val manual = detection.status == DetectionStatus.MANUAL ||
                detection.status == DetectionStatus.RESTORED
            val color = when {
                highlighted -> HIGHLIGHT_COLOR
                manual -> manualColor
                else -> confidenceColor(detection.confidence)
            }
            boxPaint.strokeWidth = (if (highlighted) BOX_WIDTH * HIGHLIGHT_STROKE else BOX_WIDTH) / z
            outlinePaint.strokeWidth = (if (highlighted) OUTLINE_WIDTH * HIGHLIGHT_STROKE else OUTLINE_WIDTH) / z

            boxRect.set(
                offsetX + detection.box.left * scale,
                offsetY + detection.box.top * scale,
                offsetX + (detection.box.left + detection.box.width) * scale,
                offsetY + (detection.box.top + detection.box.height) * scale
            )

            canvas.drawRoundRect(boxRect, corner, corner, outlinePaint)
            boxPaint.color = color
            canvas.drawRoundRect(boxRect, corner, corner, boxPaint)

            val label = if (manual) {
                "${detection.matchedPart.partNum}  ✋"
            } else {
                "${detection.partNum}  ${(detection.confidence * 100).toInt()}%"
            }
            val textWidth = labelText.measureText(label)
            val labelHeight = 40f / z
            val padding = 10f / z

            val labelTop = if (boxRect.top - labelHeight >= 0f) {
                boxRect.top - labelHeight
            } else {
                boxRect.bottom
            }
            val labelLeft = boxRect.left.coerceAtMost(width - textWidth - 2.4f * padding).coerceAtLeast(0f)

            labelRect.set(labelLeft, labelTop, labelLeft + textWidth + 2 * padding, labelTop + labelHeight)
            labelBackground.color = color
            canvas.drawRoundRect(labelRect, corner * 0.66f, corner * 0.66f, labelBackground)
            canvas.drawText(label, labelLeft + padding, labelTop + 29f / z, labelText)
        }
    }

    private fun drawRejected(canvas: Canvas) {
        if (rejectedItems.isEmpty()) return
        val scale = min(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val offsetX = (width - sourceWidth * scale) / 2f
        val offsetY = (height - sourceHeight * scale) / 2f
        val z = zoom.coerceAtLeast(1f)
        labelText.textSize = TEXT_SIZE / z
        val corner = 6f / z
        dashedBoxPaint.pathEffect = DashPathEffect(floatArrayOf(18f / z, 10f / z), 0f)

        rejectedItems.sortedBy { it.id == highlightedRejectedId }.forEach { item ->
            val highlighted = item.id == highlightedRejectedId
            val color = if (highlighted) HIGHLIGHT_COLOR else rejectedColor(item)
            boxRect.set(
                offsetX + item.box.left * scale,
                offsetY + item.box.top * scale,
                offsetX + (item.box.left + item.box.width) * scale,
                offsetY + (item.box.top + item.box.height) * scale
            )
            val factor = if (highlighted) HIGHLIGHT_STROKE else 1f
            outlinePaint.strokeWidth = OUTLINE_WIDTH * factor / z
            dashedBoxPaint.strokeWidth = BOX_WIDTH * factor / z
            dashedBoxPaint.color = color
            canvas.drawRoundRect(boxRect, corner, corner, outlinePaint)
            canvas.drawRoundRect(boxRect, corner, corner, dashedBoxPaint)

            val label = "${item.partNum}  ${(item.confidence * 100).toInt()}%"
            val textWidth = labelText.measureText(label)
            val labelHeight = 40f / z
            val padding = 10f / z
            val labelTop = if (boxRect.top - labelHeight >= 0f) boxRect.top - labelHeight else boxRect.bottom
            val labelLeft = boxRect.left.coerceAtMost(width - textWidth - 2.4f * padding).coerceAtLeast(0f)
            labelRect.set(labelLeft, labelTop, labelLeft + textWidth + 2 * padding, labelTop + labelHeight)
            labelBackground.color = color
            canvas.drawRoundRect(labelRect, corner * 0.66f, corner * 0.66f, labelBackground)
            canvas.drawText(label, labelLeft + padding, labelTop + 29f / z, labelText)
        }
    }

    companion object {
        /** Kolor ramki odrzuconego wykrycia: szary = nie sprawdzone, zielony = słusznie, czerwony = błędnie. */
        fun rejectedColor(item: RejectedDetection): Int = when (item.verdict) {
            RejectionVerdict.CORRECT -> Color.parseColor("#2E7D32")
            RejectionVerdict.WRONG -> Color.parseColor("#C62828")
            null -> Color.parseColor("#616161")
        }

        private const val OUTLINE_WIDTH = 9f
        private const val BOX_WIDTH = 5f
        private const val TEXT_SIZE = 30f
        private const val HIGHLIGHT_STROKE = 1.8f
        private val HIGHLIGHT_COLOR = Color.parseColor("#2196F3")

        fun confidenceColor(confidence: Float): Int = when {
            confidence >= Config.CONFIDENCE_ACCEPT -> Color.parseColor("#2E7D32")
            confidence >= Config.CONFIDENCE_REVIEW -> Color.parseColor("#EF6C00")
            else -> Color.parseColor("#C62828")
        }
    }
}

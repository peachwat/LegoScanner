package com.example.legoscanner.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Warstwa do ręcznego zaznaczania klocka, którego model nie rozpoznał.
 * Przeciągnięcie palcem rysuje prostokąt; krótkie stuknięcie tworzy kwadrat wokół miejsca stuknięcia.
 * Leży wewnątrz powiększanej zawartości, więc dostaje współrzędne niezależne od przybliżenia.
 */
class ManualBoxView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Wywoływane po narysowaniu ramki (współrzędne tego widoku). */
    var onBoxDrawn: ((RectF) -> Unit)? = null

    var drawingEnabled: Boolean = false
        set(value) {
            field = value
            current = null
            invalidate()
        }

    private var startX = 0f
    private var startY = 0f
    private var current: RectF? = null
    private var zoom = 1f

    private val density = resources.displayMetrics.density

    /** Kolor główny aktualnej palety aplikacji. */
    private val accent = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary, Color.MAGENTA)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ColorUtils.setAlphaComponent(accent, 0x40)
    }

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = accent
    }

    fun setZoom(value: Float) {
        zoom = value.coerceAtLeast(1f)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        // Dwa palce = przybliżanie; zostawiamy to rodzicowi.
        if (event.pointerCount > 1) {
            current = null
            invalidate()
            return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                startX = event.x
                startY = event.y
                current = RectF(startX, startY, startX, startY)
            }
            MotionEvent.ACTION_MOVE -> {
                current?.set(
                    min(startX, event.x), min(startY, event.y),
                    max(startX, event.x), max(startY, event.y)
                )
            }
            MotionEvent.ACTION_UP -> {
                val rect = current ?: return true
                val minSize = MIN_DRAG_DP * density / zoom
                val result = if (abs(rect.width()) < minSize || abs(rect.height()) < minSize) {
                    // Stuknięcie: domyślny kwadrat wokół punktu (mniejszy przy przybliżeniu).
                    val half = TAP_BOX_DP * density / zoom / 2
                    RectF(event.x - half, event.y - half, event.x + half, event.y + half)
                } else {
                    RectF(rect)
                }
                result.intersect(0f, 0f, width.toFloat(), height.toFloat())
                current = null
                invalidate()
                onBoxDrawn?.invoke(result)
                return true
            }
            MotionEvent.ACTION_CANCEL -> current = null
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!drawingEnabled) return
        val rect = current ?: return
        stroke.strokeWidth = 4f / zoom
        stroke.pathEffect = DashPathEffect(floatArrayOf(18f / zoom, 10f / zoom), 0f)
        canvas.drawRect(rect, fill)
        canvas.drawRect(rect, stroke)
    }

    private companion object {
        const val MIN_DRAG_DP = 16f
        const val TAP_BOX_DP = 56f
    }
}

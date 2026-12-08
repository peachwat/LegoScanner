package com.example.legoscanner.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.min

/**
 * Kontener, który pozwala powiększać (gest dwoma palcami) i przesuwać swoją zawartość.
 * Podwójne stuknięcie przybliża w danym miejscu albo wraca do widoku całego zdjęcia.
 *
 * Skalowane jest pierwsze dziecko (zdjęcie + nakładka z ramkami), dzięki czemu
 * ramki zawsze pokrywają się ze zdjęciem.
 */
class ZoomableFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** Wywoływane po każdej zmianie powiększenia (np. żeby ramki nie robiły się grube). */
    var onZoomChanged: ((Float) -> Unit)? = null

    var zoom = 1f
        private set

    private var translateX = 0f
    private var translateY = 0f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomAround(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        })

    private val gestureDetector = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (zoom <= MIN_ZOOM) return false
                translateX -= distanceX
                translateY -= distanceY
                applyTransform()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoom > MIN_ZOOM + 0.05f) reset() else zoomAround(DOUBLE_TAP_ZOOM, e.x, e.y)
                return true
            }
        })

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // Przy dwóch palcach przejmujemy gest, nawet gdyby dziecko chciało go obsłużyć.
        return ev.pointerCount > 1 || super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Dotknięcie przerywa animację przybliżania.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) animator?.cancel()
        // Gdy zdjęcie jest powiększone, rodzic nie powinien przechwytywać przesuwania.
        if (zoom > MIN_ZOOM || event.pointerCount > 1) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }

    private var animator: ValueAnimator? = null

    /**
     * Płynnie przybliża i przesuwa widok tak, żeby [rect] (we współrzędnych zawartości
     * przed powiększeniem) znalazł się na środku i zajmował wyraźną część ekranu.
     */
    fun zoomToRect(rect: RectF) {
        if (width == 0 || height == 0 || rect.width() <= 0f || rect.height() <= 0f) return
        val target = min(width / (rect.width() * FOCUS_MARGIN), height / (rect.height() * FOCUS_MARGIN))
            .coerceIn(FOCUS_MIN_ZOOM, FOCUS_MAX_ZOOM)
        animateTo(
            target,
            width / 2f - rect.centerX() * target,
            height / 2f - rect.centerY() * target
        )
    }

    /** Płynny powrót do widoku całego zdjęcia. */
    fun animateReset() = animateTo(MIN_ZOOM, 0f, 0f)

    private fun animateTo(targetZoom: Float, targetX: Float, targetY: Float) {
        animator?.cancel()
        val startZoom = zoom
        val startX = translateX
        val startY = translateY
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIMATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                zoom = startZoom + (targetZoom - startZoom) * t
                translateX = startX + (targetX - startX) * t
                translateY = startY + (targetY - startY) * t
                applyTransform()
            }
            start()
        }
    }

        /** Wraca do widoku całego zdjęcia. */
    fun reset() {
        animator?.cancel()
        zoom = MIN_ZOOM
        translateX = 0f
        translateY = 0f
        applyTransform()
    }

    private fun zoomAround(requested: Float, focusX: Float, focusY: Float) {
        val newZoom = requested.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = newZoom / zoom
        // Punkt pod palcami zostaje w tym samym miejscu ekranu.
        translateX = focusX - (focusX - translateX) * ratio
        translateY = focusY - (focusY - translateY) * ratio
        zoom = newZoom
        applyTransform()
    }

    private fun applyTransform() {
        // Nie pozwalamy "wyjechać" zdjęciem poza krawędzie kontenera.
        translateX = translateX.coerceIn(width - width * zoom, 0f)
        translateY = translateY.coerceIn(height - height * zoom, 0f)

        val content = getChildAt(0) ?: return
        content.pivotX = 0f
        content.pivotY = 0f
        content.scaleX = zoom
        content.scaleY = zoom
        content.translationX = translateX
        content.translationY = translateY

        onZoomChanged?.invoke(zoom)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reset()
    }

    private companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 6f
        const val DOUBLE_TAP_ZOOM = 3f
        const val FOCUS_MARGIN = 3f      // klocek zajmuje ok. 1/3 szerokości/wysokości
        const val FOCUS_MIN_ZOOM = 1.5f
        const val FOCUS_MAX_ZOOM = 4f
        const val ANIMATION_MS = 300L
    }
}

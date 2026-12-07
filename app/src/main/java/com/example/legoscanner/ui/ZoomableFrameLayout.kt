package com.example.legoscanner.ui

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.FrameLayout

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
                apply()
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
        // Gdy zdjęcie jest powiększone, rodzic nie powinien przechwytywać przesuwania.
        if (zoom > MIN_ZOOM || event.pointerCount > 1) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }

    /** Wraca do widoku całego zdjęcia. */
    fun reset() {
        zoom = MIN_ZOOM
        translateX = 0f
        translateY = 0f
        apply()
    }

    private fun zoomAround(requested: Float, focusX: Float, focusY: Float) {
        val newZoom = requested.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = newZoom / zoom
        // Punkt pod palcami zostaje w tym samym miejscu ekranu.
        translateX = focusX - (focusX - translateX) * ratio
        translateY = focusY - (focusY - translateY) * ratio
        zoom = newZoom
        apply()
    }

    private fun apply() {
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
    }
}

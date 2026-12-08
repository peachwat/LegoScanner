package com.example.legoscanner.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

class OfflineModelMissingException : Exception()
class OfflineModelUnsupportedException(message: String) : Exception(message)

/**
 * Lokalny model YOLO (Ultralytics, eksport LiteRT/TFLite) uruchamiany na telefonie – działa bez internetu.
 *
 * Pliki w app/src/main/assets:
 *  - lego_model.tflite – wyeksportowany model,
 *  - labels.txt        – nazwy klas w kolejności zgodnej z modelem (po jednej w linii).
 *
 * Obsługiwane formaty (zależą od wersji Ultralytics i opcji eksportu):
 *  - wejście NHWC (1, H, W, 3) albo NCHW (1, 3, H, W), float32, wartości 0..1,
 *  - wyjście end-to-end YOLO26 (1, 300, 6): x1, y1, x2, y2, pewność, klasa – bez NMS,
 *  - wyjście klasyczne (1, 4 + liczba klas, N) lub (1, N, 4 + liczba klas): cx, cy, w, h, wyniki klas – z NMS.
 * Współrzędne mogą być znormalizowane (0..1) albo w pikselach wejścia – rozpoznajemy to automatycznie.
 */
class OnDeviceDetector private constructor(
    private val interpreter: Interpreter,
    private val labels: List<String>
) : Detector {

    override val displayName = "YOLO26 (offline)"

    private val inputShape = interpreter.getInputTensor(0).shape()
    private val channelsFirst = inputShape.size == 4 && inputShape[1] == 3
    private val inputHeight = if (channelsFirst) inputShape[2] else inputShape[1]
    private val inputWidth = if (channelsFirst) inputShape[3] else inputShape[2]
    private val outputShape = interpreter.getOutputTensor(0).shape()

    init {
        if (interpreter.getInputTensor(0).dataType() != DataType.FLOAT32) {
            throw OfflineModelUnsupportedException(
                "Model ma wejście typu ${interpreter.getInputTensor(0).dataType()}, oczekiwano FLOAT32"
            )
        }
    }

    override suspend fun detect(photo: Bitmap, imageBase64: String): RawDetections =
        withContext(Dispatchers.Default) {
            val letterbox = Letterbox.of(photo.width, photo.height, inputWidth, inputHeight)
            val input = toInputBuffer(photo, letterbox)

            val outputSize = outputShape.fold(1) { acc, d -> acc * d }
            val output = ByteBuffer.allocateDirect(outputSize * 4).order(ByteOrder.nativeOrder())

            synchronized(interpreter) { interpreter.run(input, output) }

            output.rewind()
            val values = FloatArray(outputSize).also { output.asFloatBuffer().get(it) }

            val boxes = parse(values)
            RawDetections(
                predictions = boxes.map { it.toPrediction(letterbox, photo.width, photo.height) },
                imageWidth = photo.width,
                imageHeight = photo.height
            )
        }

    // ------------------------------------------------------------------ wejście

    private fun toInputBuffer(photo: Bitmap, lb: Letterbox): ByteBuffer {
        // Letterbox: skalowanie z zachowaniem proporcji + szare pasy (jak w Ultralytics).
        val canvasBitmap = Bitmap.createBitmap(inputWidth, inputHeight, Bitmap.Config.ARGB_8888)
        Canvas(canvasBitmap).apply {
            drawColor(Color.rgb(PAD_VALUE, PAD_VALUE, PAD_VALUE))
            val scaled = Bitmap.createScaledBitmap(photo, lb.scaledWidth, lb.scaledHeight, true)
            drawBitmap(scaled, lb.padX, lb.padY, Paint(Paint.FILTER_BITMAP_FLAG))
            if (scaled !== photo) scaled.recycle()
        }

        val pixels = IntArray(inputWidth * inputHeight)
        canvasBitmap.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
        canvasBitmap.recycle()

        val buffer = ByteBuffer.allocateDirect(pixels.size * 3 * 4).order(ByteOrder.nativeOrder())
        val floats = buffer.asFloatBuffer()

        if (channelsFirst) {
            val plane = pixels.size
            val data = FloatArray(plane * 3)
            for (i in pixels.indices) {
                val p = pixels[i]
                data[i] = ((p shr 16) and 0xFF) / 255f
                data[plane + i] = ((p shr 8) and 0xFF) / 255f
                data[2 * plane + i] = (p and 0xFF) / 255f
            }
            floats.put(data)
        } else {
            val data = FloatArray(pixels.size * 3)
            for (i in pixels.indices) {
                val p = pixels[i]
                data[3 * i] = ((p shr 16) and 0xFF) / 255f
                data[3 * i + 1] = ((p shr 8) and 0xFF) / 255f
                data[3 * i + 2] = (p and 0xFF) / 255f
            }
            floats.put(data)
        }
        buffer.rewind()
        return buffer
    }

    // ------------------------------------------------------------------ wyjście

    /** Ramka w układzie współrzędnych wejścia modelu (piksele 0..inputWidth). */
    private data class Box(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val score: Float, val classId: Int
    )

    private fun parse(values: FloatArray): List<Box> {
        val dims = outputShape.drop(1) // bez wymiaru batcha
        require(dims.size == 2) { "Nieobsługiwany kształt wyjścia: ${outputShape.contentToString()}" }
        val (a, b) = dims

        return when {
            b == 6 -> parseEndToEnd(values, rows = a, rowMajor = true)
            a == 6 -> parseEndToEnd(values, rows = b, rowMajor = false)
            else -> parseRaw(values, a, b)
        }
    }

    /** YOLO26 end-to-end: (300, 6) = x1, y1, x2, y2, pewność, klasa. Bez NMS. */
    private fun parseEndToEnd(values: FloatArray, rows: Int, rowMajor: Boolean): List<Box> {
        fun v(row: Int, col: Int) = if (rowMajor) values[row * 6 + col] else values[col * rows + row]

        val raw = (0 until rows).mapNotNull { r ->
            val score = v(r, 4)
            if (score < SCORE_THRESHOLD) null
            else Box(v(r, 0), v(r, 1), v(r, 2), v(r, 3), score, v(r, 5).toInt())
        }
        return denormalizeIfNeeded(raw)
    }

    /** Klasyczne wyjście YOLO: 4 współrzędne (cx, cy, w, h) + wynik dla każdej klasy, potem NMS. */
    private fun parseRaw(values: FloatArray, a: Int, b: Int): List<Box> {
        // Krótszy wymiar to kanały (4 + liczba klas), dłuższy – kandydaci (np. 8400).
        val channelsFirstOut = a < b
        val channels = if (channelsFirstOut) a else b
        val candidates = if (channelsFirstOut) b else a
        val numClasses = channels - 4

        if (labels.isNotEmpty() && labels.size != numClasses) {
            throw OfflineModelUnsupportedException(
                "labels.txt ma ${labels.size} klas, a model $numClasses"
            )
        }

        fun v(c: Int, i: Int) = if (channelsFirstOut) values[c * candidates + i] else values[i * channels + c]

        val boxes = ArrayList<Box>()
        for (i in 0 until candidates) {
            var best = 0
            var bestScore = v(4, i)
            for (c in 1 until numClasses) {
                val s = v(4 + c, i)
                if (s > bestScore) { bestScore = s; best = c }
            }
            if (bestScore < SCORE_THRESHOLD) continue
            val cx = v(0, i); val cy = v(1, i); val w = v(2, i); val h = v(3, i)
            boxes += Box(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, bestScore, best)
        }
        return nms(denormalizeIfNeeded(boxes))
    }

    /** Jeśli współrzędne są w zakresie 0..1, przeliczamy je na piksele wejścia modelu. */
    private fun denormalizeIfNeeded(boxes: List<Box>): List<Box> {
        if (boxes.isEmpty()) return boxes
        val maxCoord = boxes.maxOf { max(max(it.x1, it.x2), max(it.y1, it.y2)) }
        if (maxCoord > NORMALIZED_LIMIT) return boxes
        return boxes.map {
            it.copy(
                x1 = it.x1 * inputWidth, x2 = it.x2 * inputWidth,
                y1 = it.y1 * inputHeight, y2 = it.y2 * inputHeight
            )
        }
    }

    /** Non-Maximum Suppression niezależne od klasy (jeden klocek = jedna ramka). */
    private fun nms(boxes: List<Box>): List<Box> {
        val kept = ArrayList<Box>()
        val sorted = boxes.sortedByDescending { it.score }.toMutableList()
        while (sorted.isNotEmpty() && kept.size < MAX_DETECTIONS) {
            val top = sorted.removeAt(0)
            kept += top
            sorted.removeAll { iou(top, it) > IOU_THRESHOLD }
        }
        return kept
    }

    private fun iou(a: Box, b: Box): Float {
        val ix = max(0f, min(a.x2, b.x2) - max(a.x1, b.x1))
        val iy = max(0f, min(a.y2, b.y2) - max(a.y1, b.y1))
        val inter = ix * iy
        val union = (a.x2 - a.x1) * (a.y2 - a.y1) + (b.x2 - b.x1) * (b.y2 - b.y1) - inter
        return if (union <= 0f) 0f else inter / union
    }

    /** Przeliczenie z układu wejścia modelu (z letterboxem) na piksele zdjęcia. */
    private fun Box.toPrediction(lb: Letterbox, photoW: Int, photoH: Int): Prediction {
        val left = ((x1 - lb.padX) / lb.scale).coerceIn(0f, photoW.toFloat())
        val top = ((y1 - lb.padY) / lb.scale).coerceIn(0f, photoH.toFloat())
        val right = ((x2 - lb.padX) / lb.scale).coerceIn(0f, photoW.toFloat())
        val bottom = ((y2 - lb.padY) / lb.scale).coerceIn(0f, photoH.toFloat())
        return Prediction(
            x = (left + right) / 2,
            y = (top + bottom) / 2,
            width = right - left,
            height = bottom - top,
            confidence = score,
            className = labels.getOrElse(classId) { classId.toString() }
        )
    }

    private data class Letterbox(
        val scale: Float,
        val scaledWidth: Int,
        val scaledHeight: Int,
        val padX: Float,
        val padY: Float
    ) {
        companion object {
            fun of(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Letterbox {
                val scale = min(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
                val w = (srcW * scale).toInt().coerceAtLeast(1)
                val h = (srcH * scale).toInt().coerceAtLeast(1)
                return Letterbox(scale, w, h, (dstW - w) / 2f, (dstH - h) / 2f)
            }
        }
    }

    companion object {
        const val MODEL_FILE = "lego_model.tflite"
        const val LABELS_FILE = "labels.txt"

        private const val PAD_VALUE = 114
        private const val SCORE_THRESHOLD = 0.25f
        private const val IOU_THRESHOLD = 0.5f
        private const val MAX_DETECTIONS = 300
        private const val NORMALIZED_LIMIT = 1.5f
        private const val NUM_THREADS = 4

        @Volatile
        private var instance: OnDeviceDetector? = null

        /** Model ładujemy raz (ok. 20 MB) i używamy ponownie przy kolejnych skanach. */
        fun get(context: Context): OnDeviceDetector =
            instance ?: synchronized(this) {
                instance ?: load(context.applicationContext).also { instance = it }
            }

        fun isAvailable(context: Context): Boolean =
            runCatching { context.assets.open(MODEL_FILE).close() }.isSuccess

        private fun load(context: Context): OnDeviceDetector {
            val modelBytes = try {
                context.assets.open(MODEL_FILE).use { it.readBytes() }
            } catch (_: FileNotFoundException) {
                throw OfflineModelMissingException()
            }
            val labels = runCatching {
                context.assets.open(LABELS_FILE).bufferedReader().readLines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }.getOrDefault(emptyList())

            val buffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
            buffer.put(modelBytes)
            buffer.rewind()

            val options = Interpreter.Options().setNumThreads(NUM_THREADS)
            return OnDeviceDetector(Interpreter(buffer, options), labels)
        }
    }
}

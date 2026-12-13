package com.example.legoscanner.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PreparedImage(
    val bitmap: Bitmap,
    val base64: String,
    /** Nazwa pliku z galerii albo nazwa nadana zdjęciu z aparatu – zapisywana w historii. */
    val name: String = ""
)

object ImageUtils {

    private const val MAX_DIMENSION = 1024
    private const val JPEG_QUALITY = 85

    fun prepare(image: ImageProxy): PreparedImage {
        val bytes = image.planes[0].buffer.let { buffer ->
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        }

        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("Nie udało się odczytać zdjęcia")

        val name = "aparat_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        return prepare(rotate(decoded, image.imageInfo.rotationDegrees)).copy(name = name)
    }

    fun prepare(context: Context, uri: Uri): PreparedImage {
        val oriented = decodeOriented(context, uri)
        return prepare(oriented).copy(name = displayName(context, uri))
    }

    /**
     * Wczytuje zdjęcie z uwzględnieniem orientacji zapisanej w metadanych. BitmapFactory jej nie
     * stosuje, więc zdjęcia zrobione telefonem trzymanym pionowo trafiałyby do analizy obrócone
     * o 90 stopni. Od Androida 9 robi to ImageDecoder, a na starszych wersjach orientację
     * odczytuje się z EXIF i obraca ręcznie.
     */
    private fun decodeOriented(context: Context, uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        val decoded = context.contentResolver.openInputStream(uri).use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IOException("Nie udało się odczytać obrazu")
        return rotate(decoded, exifRotation(context, uri))
    }

    /** Kąt obrotu zapisany w metadanych zdjęcia (EXIF), używany na Androidzie poniżej 9. */
    private fun exifRotation(context: Context, uri: Uri): Int =
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                when (
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        }.getOrNull() ?: 0

    /** Nazwa pliku wybranego z galerii (np. IMG_20261211_101500.jpg). */
    private fun displayName(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun prepare(bitmap: Bitmap): PreparedImage {
        val scaled = scaleDown(bitmap)
        val base64 = ByteArrayOutputStream().use { stream ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        }
        return PreparedImage(scaled, base64)
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_DIMENSION) return bitmap

        val ratio = MAX_DIMENSION.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt(),
            (bitmap.height * ratio).toInt(),
            true
        )
    }
}

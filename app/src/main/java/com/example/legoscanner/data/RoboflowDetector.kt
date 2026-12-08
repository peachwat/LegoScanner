package com.example.legoscanner.data

import android.graphics.Bitmap
import com.example.legoscanner.Config
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException

class RoboflowNotConfiguredException : Exception()
class DetectionFailedException(val code: Int, val serverMessage: String?) : Exception()

/** Model trenowany i hostowany w Roboflow (wymaga internetu). */
class RoboflowDetector(private val api: RoboflowApi = ApiClient.roboflow) : Detector {

    override val displayName = "Roboflow (chmura)"

    override suspend fun detect(photo: Bitmap, imageBase64: String): RawDetections {
        val apiKey = Config.roboflowApiKey
        val modelId = Config.roboflowModelId

        if (apiKey.isBlank() || modelId.isBlank()) throw RoboflowNotConfiguredException()

        val url = "https://serverless.roboflow.com/$modelId?api_key=$apiKey"
        val body = imageBase64.toRequestBody(FORM_URLENCODED)

        val response = try {
            api.detect(url, body)
        } catch (e: HttpException) {
            val serverMessage = runCatching {
                e.response()?.errorBody()?.string()?.take(300)
            }.getOrNull()
            throw DetectionFailedException(e.code(), serverMessage)
        } catch (_: IOException) {
            throw NoNetworkException()
        }

        return RawDetections(
            predictions = response.predictions,
            imageWidth = response.image?.width ?: photo.width,
            imageHeight = response.image?.height ?: photo.height
        )
    }

    private companion object {
        val FORM_URLENCODED = "application/x-www-form-urlencoded".toMediaType()
    }
}

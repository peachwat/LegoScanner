package com.example.legoscanner.data

import com.google.gson.Gson
import retrofit2.HttpException
import java.io.File
import java.io.IOException

class SetNotFoundException(val setNum: String) : Exception()
class InvalidApiKeyException : Exception()
class RateLimitException : Exception()
class NoNetworkException : Exception()

/**
 * Pobiera listę elementów zestawu z Rebrickable.
 * Każdą pobraną listę zapisuje w pamięci telefonu, dzięki czemu zestaw otwarty raz
 * z internetem działa później także bez połączenia (tryb offline).
 */
class PartsRepository(
    private val api: RebrickableApi = ApiClient.rebrickable,
    private val progressStore: ProgressStore? = null,
    private val cacheDir: File? = null
) {

    /** true, jeśli ostatnia lista pochodzi z pamięci telefonu (brak internetu). */
    var lastLoadedFromCache: Boolean = false
        private set

    suspend fun loadSetParts(setNum: String): List<PartRow> {
        val response = try {
            api.getSetParts(setNum).also {
                saveToCache(setNum, it)
                lastLoadedFromCache = false
            }
        } catch (e: HttpException) {
            when (e.code()) {
                401, 403 -> throw InvalidApiKeyException()
                404 -> throw SetNotFoundException(setNum)
                429 -> readFromCache(setNum) ?: throw RateLimitException()
                else -> readFromCache(setNum) ?: throw e
            }
        } catch (_: IOException) {
            readFromCache(setNum) ?: throw NoNetworkException()
        }

        return response.toRows(setNum)
    }

    private fun SetPartsResponse.toRows(setNum: String): List<PartRow> =
        results
            .filterNot { it.isSpare }
            .map { it.toPartRow() }
            .map { row -> row.copy(found = progressStore?.found(setNum, row.key) ?: 0) }
            .sortedByDescending { it.required }

    private fun cacheFile(setNum: String): File? =
        cacheDir?.let { File(it, "set_${setNum.replace(Regex("[^A-Za-z0-9-]"), "_")}.json") }

    private fun saveToCache(setNum: String, response: SetPartsResponse) {
        val file = cacheFile(setNum) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(gson.toJson(response))
        }
    }

    private fun readFromCache(setNum: String): SetPartsResponse? {
        val file = cacheFile(setNum)?.takeIf { it.exists() } ?: return null
        return runCatching { gson.fromJson(file.readText(), SetPartsResponse::class.java) }
            .getOrNull()
            ?.also { lastLoadedFromCache = true }
    }

    fun applyProgress(setNum: String, parts: List<PartRow>): List<PartRow> {
        val store = progressStore ?: return parts
        return parts.map { it.copy(found = store.found(setNum, it.key)) }
    }

    private fun InventoryPart.toPartRow() = PartRow(
        partNum = part.partNum,
        name = part.name,
        colorId = color.id,
        colorName = color.name,
        colorRgb = color.rgb,
        imgUrl = part.imgUrl,
        required = quantity
    )

    private companion object {
        val gson = Gson()
    }
}

package com.example.legoscanner.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * Historia analiz zapisywana w pliku JSON w pamięci aplikacji.
 *
 * Wcześniej historia była w SharedPreferences z limitem 300 wpisów. Plik nie ma
 * praktycznego limitu rozmiaru, a limit wpisów podniesiono tak, żeby pomiary
 * nie wypychały starszych analiz. Stare wpisy są przenoszone przy pierwszym odczycie.
 */
class HistoryStore(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)
    private val gson = Gson()

    fun all(): List<ScanRecord> = synchronized(LOCK) { readAll() }.sortedByDescending { it.timestamp }

    fun save(record: ScanRecord) = synchronized(LOCK) {
        val updated = (readAll().filterNot { it.id == record.id } + record)
            .sortedByDescending { it.timestamp }
            .take(MAX_RECORDS)
        writeAll(updated)
    }

    /** Numer kolejnej analizy: o jeden większy od największego zapisanego. */
    fun nextAnalysisNumber(): Int = synchronized(LOCK) {
        (readAll().maxOfOrNull { it.analysisNo } ?: 0) + 1
    }

    fun count(): Int = synchronized(LOCK) { readAll().size }

    fun clear() = synchronized(LOCK) {
        file.delete()
        legacyPrefs().edit().remove(LEGACY_KEY).apply()
    }

    private fun readAll(): List<ScanRecord> {
        if (!file.exists()) migrateFromPreferences()
        if (!file.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<ScanRecord>>(file.readText(), TYPE)
        }.getOrNull().orEmpty()
    }

    private fun writeAll(records: List<ScanRecord>) {
        // Zapis do pliku tymczasowego i podmiana – przerwany zapis nie niszczy historii.
        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(gson.toJson(records))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun legacyPrefs() =
        appContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)

    private fun migrateFromPreferences() {
        val raw = legacyPrefs().getString(LEGACY_KEY, null) ?: return
        val old = runCatching { gson.fromJson<List<ScanRecord>>(raw, TYPE) }.getOrNull().orEmpty()
        writeAll(old)
        legacyPrefs().edit().remove(LEGACY_KEY).apply()
    }

    companion object {
        /** Wystarcza na kilkaset sesji pomiarowych; przy 20 analizach na sesję to ponad 200 sesji. */
        const val MAX_RECORDS = 5000

        private const val FILE_NAME = "scan_history.json"
        private const val LEGACY_PREFS = "lego_scanner_history"
        private const val LEGACY_KEY = "records"
        private val LOCK = Any()
        private val TYPE = object : TypeToken<List<ScanRecord>>() {}.type
    }
}

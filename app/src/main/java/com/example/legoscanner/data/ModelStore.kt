package com.example.legoscanner.data

import android.content.Context

/** Zapamiętuje, którym modelem użytkownik chce rozpoznawać klocki. */
class ModelStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var choice: ModelChoice
        get() = prefs.getString(KEY_MODEL, null)
            ?.let { runCatching { ModelChoice.valueOf(it) }.getOrNull() }
            ?: ModelChoice.CLOUD
        set(value) = prefs.edit().putString(KEY_MODEL, value.name).apply()

    private companion object {
        const val PREFS_NAME = "lego_scanner_prefs"
        const val KEY_MODEL = "model_choice"
    }
}

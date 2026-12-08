package com.example.legoscanner.data

import android.content.Context
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import com.example.legoscanner.R

/** Wybrany motyw aplikacji: jasny, ciemny albo zgodny z ustawieniami telefonu. */
class ThemeStore(context: Context) {

    enum class Mode(val nightMode: Int) {
        LIGHT(AppCompatDelegate.MODE_NIGHT_NO),
        DARK(AppCompatDelegate.MODE_NIGHT_YES),
        SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    }

    /** Paleta kolorów aplikacji. */
    enum class Palette(@StyleRes val style: Int) {
        BLUE(R.style.Theme_LegoScanner_Blue),
        PINK(R.style.Theme_LegoScanner_Pink),
        LEMON(R.style.Theme_LegoScanner_Lemon),
        GREEN(R.style.Theme_LegoScanner_Green)
    }

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var mode: Mode
        get() = prefs.getString(KEY_THEME, null)
            ?.let { runCatching { Mode.valueOf(it) }.getOrNull() }
            ?: Mode.SYSTEM
        set(value) {
            prefs.edit().putString(KEY_THEME, value.name).apply()
            apply(value)
        }

    var palette: Palette
        get() = prefs.getString(KEY_PALETTE, null)
            ?.let { runCatching { Palette.valueOf(it) }.getOrNull() }
            ?: Palette.BLUE
        set(value) = prefs.edit().putString(KEY_PALETTE, value.name).apply()

    companion object {
        private const val PREFS_NAME = "lego_scanner_prefs"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_PALETTE = "theme_palette"

        fun apply(mode: Mode) {
            if (AppCompatDelegate.getDefaultNightMode() != mode.nightMode) {
                AppCompatDelegate.setDefaultNightMode(mode.nightMode)
            }
        }
    }
}

package com.massbim.massvoid.core.util

import android.content.Context
import com.massbim.core.common.util.LocaleFormatters as CoreLocaleFormatters
import java.util.Locale

/**
 * Standar pemformatan Mass Void:
 * - Tampilan UI mendelegasikan penuh ke `com.massbim.core.common.util.LocaleFormatters`
 *   dengan `id-ID` dan satuan SI desimal konsisten (1 KB = 1.000 B, 1 GB = 1.000.000.000 B).
 * - Logika internal, query database, kunci preferensi, dan JSON memakai `Locale.ROOT`.
 */
object LocaleFormatters {

    val DISPLAY_LOCALE: Locale = CoreLocaleFormatters.DISPLAY_LOCALE
    val INTERNAL_LOCALE: Locale = CoreLocaleFormatters.INTERNAL_LOCALE

    fun formatFileSizeDisplay(context: Context, bytes: Long): String {
        return CoreLocaleFormatters.formatFileSizeDisplay(context, bytes, DISPLAY_LOCALE)
    }

    fun formatShortFileSizeDisplay(context: Context, bytes: Long): String {
        return CoreLocaleFormatters.formatShortFileSizeDisplay(context, bytes, DISPLAY_LOCALE)
    }

    fun formatPercentageDisplay(fraction: Float): String {
        return CoreLocaleFormatters.formatPercentageDisplay(fraction, DISPLAY_LOCALE)
    }

    fun normalizeInternalKey(raw: String): String {
        return CoreLocaleFormatters.normalizeInternalKey(raw)
    }

    fun formatInternalDecimal(value: Double, decimals: Int = 2): String {
        return CoreLocaleFormatters.formatInternalDecimal(value, decimals)
    }
}

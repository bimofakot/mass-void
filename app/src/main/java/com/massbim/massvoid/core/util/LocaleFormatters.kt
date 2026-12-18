package com.massbim.massvoid.core.util

import android.content.Context
import android.content.res.Configuration
import android.text.format.Formatter
import java.util.Locale

/**
 * Standar pemformatan Mass Void:
 * - Tampilan UI memakai Locale("id", "ID") + Formatter.formatFileSize() (SI desimal: 1 GB = 1.000.000.000 B).
 * - Logika internal, query database, kunci preferensi, dan JSON wajib memakai Locale.ROOT.
 */
object LocaleFormatters {

    val DISPLAY_LOCALE: Locale = Locale.forLanguageTag("id-ID")
    val INTERNAL_LOCALE: Locale = Locale.ROOT

    fun formatFileSizeDisplay(context: Context, bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        val localizedContext = createDisplayLocaleContext(context)
        return Formatter.formatFileSize(localizedContext, safeBytes)
    }

    fun formatShortFileSizeDisplay(context: Context, bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        val localizedContext = createDisplayLocaleContext(context)
        return Formatter.formatShortFileSize(localizedContext, safeBytes)
    }

    fun formatPercentageDisplay(fraction: Float): String {
        val clamped = fraction.coerceIn(0f, 1f) * 100f
        return String.format(DISPLAY_LOCALE, "%.1f%%", clamped)
    }

    fun normalizeInternalKey(raw: String): String {
        return raw.trim().lowercase(INTERNAL_LOCALE)
    }

    fun formatInternalDecimal(value: Double, decimals: Int = 2): String {
        return String.format(INTERNAL_LOCALE, "%.${decimals}f", value)
    }

    private fun createDisplayLocaleContext(context: Context): Context {
        val config = Configuration(context.resources.configuration).apply {
            setLocale(DISPLAY_LOCALE)
        }
        return context.createConfigurationContext(config)
    }
}

package com.massbim.massvoid.core.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FormatterLocaleTest {

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `display size uses SI decimal and id-ID locale regardless of default JVM locale`() {
        Locale.setDefault(Locale.US)
        val context = ApplicationProvider.getApplicationContext<Context>()

        val formattedOneGb = LocaleFormatters.formatFileSizeDisplay(context, 1_000_000_000L)
        assertTrue("Expected GB unit in '$formattedOneGb'", formattedOneGb.contains("GB"))

        val formattedHalfGb = LocaleFormatters.formatFileSizeDisplay(context, 1_500_000_000L)
        assertTrue(
            "Expected Indonesian decimal comma in '$formattedHalfGb'",
            formattedHalfGb.contains("1,50") || formattedHalfGb.contains("1,5"),
        )

        assertEquals("1,02 KB", LocaleFormatters.formatFileSizeDisplay(context, 1_024L))
        assertEquals("1,00 MB", LocaleFormatters.formatFileSizeDisplay(context, 1_000_000L))
    }

    @Test
    fun `internal formatting and keys strictly use Locale ROOT`() {
        Locale.setDefault(Locale.forLanguageTag("id-ID"))

        assertEquals("12.35", LocaleFormatters.formatInternalDecimal(12.345, decimals = 2))
        assertEquals("void_trash_cache", LocaleFormatters.normalizeInternalKey("  VOID_TRASH_CACHE "))
        assertEquals("75,5%", LocaleFormatters.formatPercentageDisplay(0.755f))
    }
}

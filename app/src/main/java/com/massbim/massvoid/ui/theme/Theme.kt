package com.massbim.massvoid.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.core.ui.theme.LocalMassbimSemanticColors
import com.massbim.core.ui.theme.LocalReduceMotion as CoreLocalReduceMotion
import com.massbim.core.ui.theme.MassbimDarkSemanticColors
import com.massbim.core.ui.theme.MassbimLightSemanticColors

enum class ThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

val LocalReduceMotion = staticCompositionLocalOf { false }

private fun readReduceMotionSetting(context: android.content.Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale == 0f
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MassVoidTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> MassVoidDarkColorScheme
        else -> MassVoidLightColorScheme
    }

    var reduceMotion by remember(context) {
        mutableStateOf(readReduceMotionSetting(context))
    }

    LifecycleResumeEffect(context) {
        reduceMotion = readReduceMotionSetting(context)
        onPauseOrDispose {}
    }

    // Standard motion keeps utility controls crisp and responsive without bouncy overshoot.
    val motionScheme = MotionScheme.standard()

    val semanticColors = if (darkTheme) {
        MassbimDarkSemanticColors
    } else {
        MassbimLightSemanticColors
    }

    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        CoreLocalReduceMotion provides reduceMotion,
        LocalMassbimSemanticColors provides semanticColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MassVoidTypography,
            shapes = MassVoidShapes,
            motionScheme = motionScheme,
            content = content,
        )
    }
}

package com.massvoid.massbim.core.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import com.massvoid.massbim.R

enum class LauncherIconStyle(
    val key: String,
    val aliasClassName: String,
    @param:StringRes val labelRes: Int,
) {
    DEFAULT("default", "com.massvoid.massbim.MainLauncherDefault", R.string.settings_icon_default),
    EMERALD("emerald", "com.massvoid.massbim.MainLauncherEmerald", R.string.settings_icon_emerald),
    MONO("mono", "com.massvoid.massbim.MainLauncherMono", R.string.settings_icon_mono),
    SLATE("slate", "com.massvoid.massbim.MainLauncherSlate", R.string.settings_icon_slate);

    companion object {
        fun fromKey(key: String?): LauncherIconStyle =
            entries.firstOrNull { it.key == key } ?: DEFAULT

        fun fromKeyOrAlias(value: String?): LauncherIconStyle {
            val normalized = value?.trim()?.lowercase(java.util.Locale.ROOT) ?: return DEFAULT
            return entries.firstOrNull {
                it.key.lowercase(java.util.Locale.ROOT) == normalized ||
                    it.aliasClassName.lowercase(java.util.Locale.ROOT) == normalized
            } ?: DEFAULT
        }
    }
}

object AppIconManager {

    fun switchIcon(context: Context, style: LauncherIconStyle) {
        val pm = context.packageManager
        val packageName = context.packageName

        for (entry in LauncherIconStyle.entries) {
            val componentName = ComponentName(packageName, entry.aliasClassName)
            val desiredState = if (entry == style) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            val currentState = pm.getComponentEnabledSetting(componentName)
            if (currentState != desiredState) {
                pm.setComponentEnabledSetting(
                    componentName,
                    desiredState,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }

    fun detectCurrentStyle(context: Context): LauncherIconStyle {
        val pm = context.packageManager
        val packageName = context.packageName
        for (entry in LauncherIconStyle.entries) {
            val state = pm.getComponentEnabledSetting(ComponentName(packageName, entry.aliasClassName))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return entry
            }
        }
        return LauncherIconStyle.DEFAULT
    }
}

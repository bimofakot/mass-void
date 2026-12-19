package com.massbim.massvoid.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.massbim.massvoid.MainActivity
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.AppIconManager

enum class MassVoidShortcutAction(
    val shortcutId: String,
    val intentAction: String,
    val rank: Int,
) {
    OPEN_AUDIT(
        shortcutId = "massvoid_shortcut_audit",
        intentAction = "com.massbim.massvoid.action.SHORTCUT_AUDIT",
        rank = 0,
    ),
    OPEN_SAFE_JUNK(
        shortcutId = "massvoid_shortcut_safe_junk",
        intentAction = "com.massbim.massvoid.action.SHORTCUT_SAFE_JUNK",
        rank = 1,
    ),
    OPEN_CACHE_CLEANER(
        shortcutId = "massvoid_shortcut_cache_cleaner",
        intentAction = "com.massbim.massvoid.action.SHORTCUT_CACHE_CLEANER",
        rank = 2,
    ),
    OPEN_TRASH(
        shortcutId = "massvoid_shortcut_trash",
        intentAction = "com.massbim.massvoid.action.SHORTCUT_TRASH",
        rank = 3,
    );

    companion object {
        const val EXTRA_SHORTCUT_DESTINATION: String = "extra_massvoid_shortcut_destination"

        fun fromIntent(intent: Intent?): MassVoidShortcutAction? {
            if (intent == null) return null
            val action = intent.action
            if (!action.isNullOrBlank()) {
                entries.firstOrNull { it.intentAction == action }?.let { return it }
            }
            val extraId = intent.getStringExtra(EXTRA_SHORTCUT_DESTINATION) ?: return null
            return entries.firstOrNull { it.shortcutId == extraId || it.name == extraId }
        }
    }
}

object MassVoidShortcutRouter {

    /**
     * Intent aman untuk eksekusi internal (widget Glance & PendingIntent notifikasi)
     * menuju [MainActivity] sebagai singleTop.
     */
    fun buildInternalActivityIntent(
        context: Context,
        destination: MassVoidShortcutAction,
    ): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = destination.intentAction
            putExtra(MassVoidShortcutAction.EXTRA_SHORTCUT_DESTINATION, destination.shortcutId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    /**
     * Intent untuk Android Launcher Shortcut (menggunakan alias peluncur aktif yang exported=true)
     * agar kompatibel penuh dengan ganti ikon peluncur Mass Void.
     */
    fun buildLauncherShortcutIntent(
        context: Context,
        destination: MassVoidShortcutAction,
    ): Intent {
        val activeAlias = resolveActiveLauncherAliasComponent(context)
        return Intent(destination.intentAction).apply {
            component = activeAlias
            putExtra(MassVoidShortcutAction.EXTRA_SHORTCUT_DESTINATION, destination.shortcutId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    fun resolveActiveLauncherAliasComponent(context: Context): ComponentName {
        val activeStyle = runCatching {
            AppIconManager.detectCurrentStyle(context)
        }.getOrDefault(com.massbim.massvoid.core.util.LauncherIconStyle.DEFAULT)
        val candidate = ComponentName(context.packageName, activeStyle.aliasClassName)
        val state = runCatching {
            context.packageManager.getComponentEnabledSetting(candidate)
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            ComponentName(
                context.packageName,
                com.massbim.massvoid.core.util.LauncherIconStyle.DEFAULT.aliasClassName,
            )
        } else {
            candidate
        }
    }

    fun syncDynamicShortcuts(context: Context): Boolean {
        return runCatching {
            val specs = listOf(
                Triple(
                    MassVoidShortcutAction.OPEN_AUDIT,
                    context.getString(R.string.shortcut_audit_short) to context.getString(R.string.shortcut_audit_long),
                    R.drawable.ic_shortcut_audit,
                ),
                Triple(
                    MassVoidShortcutAction.OPEN_SAFE_JUNK,
                    context.getString(R.string.shortcut_junk_short) to context.getString(R.string.shortcut_junk_long),
                    R.drawable.ic_shortcut_junk,
                ),
                Triple(
                    MassVoidShortcutAction.OPEN_CACHE_CLEANER,
                    context.getString(R.string.shortcut_cache_short) to context.getString(R.string.shortcut_cache_long),
                    R.drawable.ic_shortcut_cache,
                ),
                Triple(
                    MassVoidShortcutAction.OPEN_TRASH,
                    context.getString(R.string.shortcut_trash_short) to context.getString(R.string.shortcut_trash_long),
                    R.drawable.ic_shortcut_trash,
                ),
            )

            val maxCount = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
                .takeIf { it > 0 }
                ?: specs.size

            val shortcuts = specs.take(maxCount).map { (destination, labels, iconRes) ->
                ShortcutInfoCompat.Builder(context, destination.shortcutId)
                    .setShortLabel(labels.first)
                    .setLongLabel(labels.second)
                    .setIcon(IconCompat.createWithResource(context, iconRes))
                    .setRank(destination.rank)
                    .setIntent(buildLauncherShortcutIntent(context, destination))
                    .build()
            }

            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }.getOrDefault(false)
    }
}

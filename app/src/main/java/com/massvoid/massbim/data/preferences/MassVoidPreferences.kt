package com.massvoid.massbim.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.massvoid.massbim.core.util.LauncherIconStyle
import com.massvoid.massbim.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.massVoidPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "massvoid_preferences",
)

data class UserPreferencesState(
    val isLoaded: Boolean = false,
    val consentAccepted: Boolean = false,
    val permissionPromptHandled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val launcherIconStyle: LauncherIconStyle = LauncherIconStyle.DEFAULT,
    val trashRetentionDays: Int = MassVoidPreferencesRepository.DEFAULT_TRASH_RETENTION_DAYS,
)

data class CachedReleaseMetadata(
    val etag: String? = null,
    val releaseJson: String? = null,
)

class MassVoidPreferencesRepository(private val context: Context) {

    companion object {
        const val DEFAULT_TRASH_RETENTION_DAYS: Int = 14
        val ALLOWED_TRASH_RETENTION_DAYS: List<Int> = listOf(7, 14, 30)

        fun sanitizeRetentionDays(rawDays: Int?): Int {
            return if (rawDays != null && rawDays in ALLOWED_TRASH_RETENTION_DAYS) {
                rawDays
            } else {
                DEFAULT_TRASH_RETENTION_DAYS
            }
        }
    }

    private object Keys {
        val CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
        val PERMISSION_PROMPT_HANDLED = booleanPreferencesKey("permission_prompt_handled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val LAUNCHER_ICON_STYLE = stringPreferencesKey("launcher_icon_style")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val LAST_UPDATE_ETAG = stringPreferencesKey("last_update_etag")
        val LAST_CHECKED_RELEASE_JSON = stringPreferencesKey("last_checked_release_json")
    }

    val preferencesFlow: Flow<UserPreferencesState> = context.massVoidPreferencesDataStore.data.map { prefs ->
        UserPreferencesState(
            isLoaded = true,
            consentAccepted = prefs[Keys.CONSENT_ACCEPTED] ?: false,
            permissionPromptHandled = prefs[Keys.PERMISSION_PROMPT_HANDLED] ?: false,
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            launcherIconStyle = LauncherIconStyle.fromKey(prefs[Keys.LAUNCHER_ICON_STYLE]),
            trashRetentionDays = sanitizeRetentionDays(prefs[Keys.TRASH_RETENTION_DAYS]),
        )
    }

    suspend fun readCachedReleaseMetadata(): CachedReleaseMetadata {
        val prefs = context.massVoidPreferencesDataStore.data.first()
        return CachedReleaseMetadata(
            etag = prefs[Keys.LAST_UPDATE_ETAG],
            releaseJson = prefs[Keys.LAST_CHECKED_RELEASE_JSON],
        )
    }

    suspend fun readTrashRetentionDays(): Int {
        val prefs = context.massVoidPreferencesDataStore.data.first()
        return sanitizeRetentionDays(prefs[Keys.TRASH_RETENTION_DAYS])
    }

    suspend fun saveCachedReleaseMetadata(etag: String?, releaseJson: String) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            if (!etag.isNullOrBlank()) {
                prefs[Keys.LAST_UPDATE_ETAG] = etag
            } else {
                val _ = prefs.remove(Keys.LAST_UPDATE_ETAG)
            }
            prefs[Keys.LAST_CHECKED_RELEASE_JSON] = releaseJson
        }
    }

    suspend fun acceptConsent() {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.CONSENT_ACCEPTED] = true
        }
    }

    suspend fun markPermissionPromptHandled() {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.PERMISSION_PROMPT_HANDLED] = true
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.storageKey
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = enabled
        }
    }

    suspend fun setLauncherIconStyle(style: LauncherIconStyle) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.LAUNCHER_ICON_STYLE] = style.key
        }
    }

    suspend fun setTrashRetentionDays(days: Int) {
        val sanitized = sanitizeRetentionDays(days)
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.TRASH_RETENTION_DAYS] = sanitized
        }
    }

    suspend fun applyRestoredSettings(
        themeMode: ThemeMode,
        dynamicColorEnabled: Boolean,
        launcherIconStyle: LauncherIconStyle,
    ) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = themeMode.storageKey
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = dynamicColorEnabled
            prefs[Keys.LAUNCHER_ICON_STYLE] = launcherIconStyle.key
        }
    }
}

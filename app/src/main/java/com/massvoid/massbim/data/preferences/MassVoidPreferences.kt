package com.massvoid.massbim.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
)

data class CachedReleaseMetadata(
    val etag: String? = null,
    val releaseJson: String? = null,
)

class MassVoidPreferencesRepository(private val context: Context) {

    private object Keys {
        val CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
        val PERMISSION_PROMPT_HANDLED = booleanPreferencesKey("permission_prompt_handled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val LAUNCHER_ICON_STYLE = stringPreferencesKey("launcher_icon_style")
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
        )
    }

    suspend fun readCachedReleaseMetadata(): CachedReleaseMetadata {
        val prefs = context.massVoidPreferencesDataStore.data.first()
        return CachedReleaseMetadata(
            etag = prefs[Keys.LAST_UPDATE_ETAG],
            releaseJson = prefs[Keys.LAST_CHECKED_RELEASE_JSON],
        )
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

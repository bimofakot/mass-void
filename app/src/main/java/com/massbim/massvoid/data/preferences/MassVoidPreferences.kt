package com.massbim.massvoid.data.preferences

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.massbim.massvoid.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.massVoidPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "massvoid_preferences",
)

data class UserPreferencesState(
    val isLoaded: Boolean = false,
    val consentAccepted: Boolean = false,
    val permissionPromptHandled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val trashRetentionDays: Int = MassVoidPreferencesRepository.DEFAULT_TRASH_RETENTION_DAYS,
    val auditReminderIntervalDays: Int = MassVoidPreferencesRepository.DEFAULT_AUDIT_REMINDER_DAYS,
    val lastAuditEpochMs: Long = 0L,
)

data class CachedReleaseMetadata(
    val etag: String? = null,
    val releaseJson: String? = null,
)

class MassVoidPreferencesRepository(private val context: Context) {

    companion object {
        const val DEFAULT_TRASH_RETENTION_DAYS: Int = 14
        val ALLOWED_TRASH_RETENTION_DAYS: List<Int> = listOf(7, 14, 30)

        const val DEFAULT_AUDIT_REMINDER_DAYS: Int = 0
        val ALLOWED_AUDIT_REMINDER_DAYS: List<Int> = listOf(0, 7, 14)

        fun sanitizeRetentionDays(rawDays: Int?): Int {
            return if (rawDays != null && rawDays in ALLOWED_TRASH_RETENTION_DAYS) {
                rawDays
            } else {
                DEFAULT_TRASH_RETENTION_DAYS
            }
        }

        fun sanitizeAuditReminderDays(rawDays: Int?): Int {
            return if (rawDays != null && rawDays in ALLOWED_AUDIT_REMINDER_DAYS) {
                rawDays
            } else {
                DEFAULT_AUDIT_REMINDER_DAYS
            }
        }

        fun sanitizeDynamicColor(
            enabled: Boolean,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): Boolean = sdkInt >= Build.VERSION_CODES.S && enabled
    }

    private object Keys {
        val CONSENT_ACCEPTED = booleanPreferencesKey("consent_accepted")
        val PERMISSION_PROMPT_HANDLED = booleanPreferencesKey("permission_prompt_handled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val AUDIT_REMINDER_DAYS = intPreferencesKey("audit_reminder_interval_days")
        val LAST_AUDIT_EPOCH_MS = longPreferencesKey("last_audit_epoch_ms")
        val LAST_UPDATE_ETAG = stringPreferencesKey("last_update_etag")
        val LAST_CHECKED_RELEASE_JSON = stringPreferencesKey("last_checked_release_json")
    }

    private val safeDataFlow: Flow<Preferences> = context.massVoidPreferencesDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val preferencesFlow: Flow<UserPreferencesState> = safeDataFlow.map { prefs ->
        UserPreferencesState(
            isLoaded = true,
            consentAccepted = prefs[Keys.CONSENT_ACCEPTED] ?: false,
            permissionPromptHandled = prefs[Keys.PERMISSION_PROMPT_HANDLED] ?: false,
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            dynamicColorEnabled = sanitizeDynamicColor(prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false),
            trashRetentionDays = sanitizeRetentionDays(prefs[Keys.TRASH_RETENTION_DAYS]),
            auditReminderIntervalDays = sanitizeAuditReminderDays(prefs[Keys.AUDIT_REMINDER_DAYS]),
            lastAuditEpochMs = (prefs[Keys.LAST_AUDIT_EPOCH_MS] ?: 0L).coerceAtLeast(0L),
        )
    }

    suspend fun readCachedReleaseMetadata(): CachedReleaseMetadata {
        val prefs = safeDataFlow.first()
        return CachedReleaseMetadata(
            etag = prefs[Keys.LAST_UPDATE_ETAG],
            releaseJson = prefs[Keys.LAST_CHECKED_RELEASE_JSON],
        )
    }

    suspend fun readTrashRetentionDays(): Int {
        val prefs = safeDataFlow.first()
        return sanitizeRetentionDays(prefs[Keys.TRASH_RETENTION_DAYS])
    }

    suspend fun readAuditReminderIntervalDays(): Int {
        val prefs = safeDataFlow.first()
        return sanitizeAuditReminderDays(prefs[Keys.AUDIT_REMINDER_DAYS])
    }

    suspend fun readLastAuditEpochMs(): Long {
        val prefs = safeDataFlow.first()
        return (prefs[Keys.LAST_AUDIT_EPOCH_MS] ?: 0L).coerceAtLeast(0L)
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

    suspend fun setTrashRetentionDays(days: Int) {
        val sanitized = sanitizeRetentionDays(days)
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.TRASH_RETENTION_DAYS] = sanitized
        }
    }

    suspend fun setAuditReminderIntervalDays(days: Int) {
        val sanitized = sanitizeAuditReminderDays(days)
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.AUDIT_REMINDER_DAYS] = sanitized
        }
    }

    suspend fun recordLastAuditTimestamp(epochMs: Long = System.currentTimeMillis()) {
        context.massVoidPreferencesDataStore.edit { prefs ->
            prefs[Keys.LAST_AUDIT_EPOCH_MS] = epochMs.coerceAtLeast(0L)
        }
    }
}

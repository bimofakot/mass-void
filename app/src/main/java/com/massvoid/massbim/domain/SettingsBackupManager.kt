package com.massvoid.massbim.domain

import com.massvoid.massbim.core.util.LauncherIconStyle
import com.massvoid.massbim.data.local.entity.WhitelistEntity
import com.massvoid.massbim.data.preferences.UserPreferencesState
import com.massvoid.massbim.ui.theme.ThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
data class MassVoidBackupPayload(
    val schemaVersion: Int = SettingsBackupManager.CURRENT_SCHEMA_VERSION,
    val appId: String = SettingsBackupManager.APP_ID,
    val exportedAtEpochMs: Long,
    val settings: BackupSettingsPayload,
    val whitelist: List<WhitelistBackupEntry> = emptyList(),
)

@Serializable
data class BackupSettingsPayload(
    val themeMode: String = ThemeMode.SYSTEM.storageKey,
    val dynamicColorEnabled: Boolean = false,
    val selectedLauncherAlias: String = LauncherIconStyle.DEFAULT.aliasClassName,
)

@Serializable
data class WhitelistBackupEntry(
    val canonicalPath: String,
    val displayName: String,
    val treeUriString: String? = null,
    val addedAtEpochMs: Long = 0L,
    val isUserProtected: Boolean = true,
)

enum class BackupErrorReason {
    CORRUPT_OR_INVALID_JSON,
    INVALID_APP_ID,
    UNSUPPORTED_SCHEMA_VERSION,
}

sealed interface BackupParseResult {
    data class Success(val payload: MassVoidBackupPayload) : BackupParseResult
    data class Failure(val reason: BackupErrorReason) : BackupParseResult
}

object SettingsBackupManager {

    const val CURRENT_SCHEMA_VERSION: Int = 1
    const val APP_ID: String = "mass_void"
    const val DEFAULT_BACKUP_FILE_NAME: String = "MassVoid-Backup-v0.2.0.json"

    private val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun buildPayload(
        preferences: UserPreferencesState,
        whitelistEntries: List<WhitelistEntity>,
        exportedAtEpochMs: Long = System.currentTimeMillis(),
    ): MassVoidBackupPayload {
        return MassVoidBackupPayload(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appId = APP_ID,
            exportedAtEpochMs = exportedAtEpochMs,
            settings = BackupSettingsPayload(
                themeMode = preferences.themeMode.storageKey.lowercase(Locale.ROOT),
                dynamicColorEnabled = preferences.dynamicColorEnabled,
                selectedLauncherAlias = preferences.launcherIconStyle.aliasClassName,
            ),
            whitelist = whitelistEntries.mapNotNull { entry ->
                val normalized = WhitelistMatcher.normalizePath(entry.canonicalPath)
                if (normalized.isEmpty()) {
                    null
                } else {
                    WhitelistBackupEntry(
                        canonicalPath = normalized,
                        displayName = entry.displayName.ifBlank {
                            WhitelistMatcher.extractFolderDisplayName(normalized)
                        },
                        treeUriString = entry.treeUriString,
                        addedAtEpochMs = entry.addedAtEpochMs,
                        isUserProtected = entry.isUserProtected,
                    )
                }
            },
        )
    }

    fun serialize(payload: MassVoidBackupPayload): String {
        return json.encodeToString(MassVoidBackupPayload.serializer(), payload)
    }

    fun deserialize(rawJson: String): BackupParseResult {
        if (rawJson.isBlank()) {
            return BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON)
        }

        val parsed = try {
            json.decodeFromString(MassVoidBackupPayload.serializer(), rawJson)
        } catch (_: SerializationException) {
            return BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON)
        } catch (_: IllegalArgumentException) {
            return BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON)
        }

        if (parsed.appId.trim().lowercase(Locale.ROOT) != APP_ID) {
            return BackupParseResult.Failure(BackupErrorReason.INVALID_APP_ID)
        }

        if (parsed.schemaVersion !in 1..CURRENT_SCHEMA_VERSION) {
            return BackupParseResult.Failure(BackupErrorReason.UNSUPPORTED_SCHEMA_VERSION)
        }

        val sanitizedWhitelist = parsed.whitelist.mapNotNull { item ->
            val normalizedPath = WhitelistMatcher.normalizePath(item.canonicalPath)
            if (normalizedPath.isEmpty()) {
                null
            } else {
                item.copy(
                    canonicalPath = normalizedPath,
                    displayName = item.displayName.trim().ifEmpty {
                        WhitelistMatcher.extractFolderDisplayName(normalizedPath)
                    },
                )
            }
        }

        return BackupParseResult.Success(
            parsed.copy(whitelist = sanitizedWhitelist),
        )
    }
}

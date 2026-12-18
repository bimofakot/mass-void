package com.massbim.massvoid.domain

import com.massbim.massvoid.core.util.LauncherIconStyle
import com.massbim.massvoid.data.local.entity.WhitelistEntity
import com.massbim.massvoid.data.preferences.UserPreferencesState
import com.massbim.massvoid.ui.theme.ThemeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class SettingsBackupManagerTest {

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
    fun `round-trip serialize and deserialize preserves settings and whitelist using Locale ROOT`() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        val preferences = UserPreferencesState(
            isLoaded = true,
            consentAccepted = true,
            permissionPromptHandled = true,
            themeMode = ThemeMode.DARK,
            dynamicColorEnabled = true,
            launcherIconStyle = LauncherIconStyle.EMERALD,
        )
        val whitelist = listOf(
            WhitelistEntity(
                id = 1L,
                canonicalPath = "/storage/emulated/0/Foto",
                displayName = "Foto",
                treeUriString = "content://com.android.externalstorage.documents/tree/primary%3AFoto",
                addedAtEpochMs = 1_700_000_000_000L,
                isUserProtected = true,
            ),
            WhitelistEntity(
                id = 2L,
                canonicalPath = "/storage/emulated/0/Kerja",
                displayName = "Kerja",
                treeUriString = null,
                addedAtEpochMs = 1_700_000_100_000L,
                isUserProtected = true,
            ),
        )

        val payload = SettingsBackupManager.buildPayload(
            preferences = preferences,
            whitelistEntries = whitelist,
            exportedAtEpochMs = 1_765_800_000_000L,
        )
        val rawJson = SettingsBackupManager.serialize(payload)

        assertTrue(rawJson.contains("\"schemaVersion\": 1"))
        assertTrue(rawJson.contains("\"appId\": \"mass_void\""))

        val result = SettingsBackupManager.deserialize(rawJson)
        assertTrue(result is BackupParseResult.Success)
        val restored = (result as BackupParseResult.Success).payload

        assertEquals(1, restored.schemaVersion)
        assertEquals("mass_void", restored.appId)
        assertEquals(1_765_800_000_000L, restored.exportedAtEpochMs)
        assertEquals("dark", restored.settings.themeMode)
        assertTrue(restored.settings.dynamicColorEnabled)
        assertEquals(LauncherIconStyle.EMERALD.aliasClassName, restored.settings.selectedLauncherAlias)
        assertEquals(2, restored.whitelist.size)
        assertEquals("/storage/emulated/0/Foto", restored.whitelist[0].canonicalPath)
        assertEquals("/storage/emulated/0/Kerja", restored.whitelist[1].canonicalPath)
    }

    @Test
    fun `deserialize rejects wrong appId cleanly`() {
        val wrongAppIdJson = """
            {
              "schemaVersion": 1,
              "appId": "some_other_cleaner",
              "exportedAtEpochMs": 1765800000000,
              "settings": {
                "themeMode": "system",
                "dynamicColorEnabled": false,
                "selectedLauncherAlias": "com.massbim.massvoid.MainLauncherDefault"
              },
              "whitelist": []
            }
        """.trimIndent()

        val result = SettingsBackupManager.deserialize(wrongAppIdJson)
        assertEquals(
            BackupParseResult.Failure(BackupErrorReason.INVALID_APP_ID),
            result,
        )
    }

    @Test
    fun `deserialize rejects unsupported schemaVersion cleanly`() {
        val futureSchemaJson = """
            {
              "schemaVersion": 99,
              "appId": "mass_void",
              "exportedAtEpochMs": 1765800000000,
              "settings": {
                "themeMode": "light",
                "dynamicColorEnabled": false,
                "selectedLauncherAlias": "default"
              },
              "whitelist": []
            }
        """.trimIndent()

        val result = SettingsBackupManager.deserialize(futureSchemaJson)
        assertEquals(
            BackupParseResult.Failure(BackupErrorReason.UNSUPPORTED_SCHEMA_VERSION),
            result,
        )
    }

    @Test
    fun `deserialize handles corrupt or empty json without crashing`() {
        assertEquals(
            BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON),
            SettingsBackupManager.deserialize(""),
        )
        assertEquals(
            BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON),
            SettingsBackupManager.deserialize("{corrupt_json:::[123"),
        )
        assertEquals(
            BackupParseResult.Failure(BackupErrorReason.CORRUPT_OR_INVALID_JSON),
            SettingsBackupManager.deserialize("""{"appId": "mass_void"}"""),
        )
    }

    @Test
    fun `deserialize ignores unknown keys cleanly`() {
        val jsonWithExtraKeys = """
            {
              "schemaVersion": 1,
              "appId": "mass_void",
              "exportedAtEpochMs": 1765800000000,
              "futureTopLevelFlag": true,
              "settings": {
                "themeMode": "light",
                "dynamicColorEnabled": true,
                "selectedLauncherAlias": "mono",
                "extraSetting": "ignored"
              },
              "whitelist": [
                {
                  "canonicalPath": "/storage/emulated/0/Unduhan/",
                  "displayName": "Unduhan",
                  "extraItemField": 42
                }
              ]
            }
        """.trimIndent()

        val result = SettingsBackupManager.deserialize(jsonWithExtraKeys)
        assertTrue(result is BackupParseResult.Success)
        val payload = (result as BackupParseResult.Success).payload
        assertEquals(1, payload.whitelist.size)
        assertEquals("/storage/emulated/0/Unduhan", payload.whitelist[0].canonicalPath)
        assertEquals(LauncherIconStyle.MONO, LauncherIconStyle.fromKeyOrAlias(payload.settings.selectedLauncherAlias))
        assertEquals(LauncherIconStyle.SLATE, LauncherIconStyle.fromKeyOrAlias("com.massvoid.massbim.MainLauncherSlate"))
    }
}

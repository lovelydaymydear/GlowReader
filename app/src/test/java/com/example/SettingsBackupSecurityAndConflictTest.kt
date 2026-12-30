package com.example

import com.example.data.local.AiProviderOption
import com.example.data.local.BookListenedPosition
import com.example.data.local.GeminiApiKeyEntry
import com.example.data.local.ReaderPreferences
import com.example.data.local.SettingsBackupCodec
import com.example.data.local.UserAiSettings
import com.example.engine.LocalBackupEngine
import com.example.engine.LocalBackupPayload
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.ReaderThemeMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsBackupSecurityAndConflictTest {

    private fun preferencesWithSecrets(): ReaderPreferences = ReaderPreferences(
        themeMode = ReaderThemeMode.NIGHT,
        appTabPosition = AppTabPosition.BOTTOM_SHEET_MENU,
        appBrandIconStyle = AppBrandIconStyle.VINYL_STAGE,
        fontSizeSp = 21f,
        translationTargetLang = "English",
        cloudSyncBooksEnabled = false,
        cloudSyncProgressEnabled = false,
        cloudSyncHighlightsEnabled = false,
        cloudSyncHistoryEnabled = false,
        cloudSyncSettingsEnabled = false,
        underlineHighlightIds = setOf("hl_secret_1"),
        lastListenedPositions = mapOf(
            "book_1" to BookListenedPosition(
                bookId = "book_1",
                chapterIndex = 2,
                charOffset = 42,
                updatedAtMillis = 1735560000000L
            )
        ),
        aiSettings = UserAiSettings(
            provider = AiProviderOption.GEMINI_API,
            apiKeys = mapOf(
                AiProviderOption.GEMINI_API.name to "AIzaSECRET_GEMINI_KEY_987654321",
                AiProviderOption.OPENAI.name to "sk-SECRET_OPENAI_KEY_123456789",
                AiProviderOption.ANTHROPIC.name to "sk-ant-SECRET_ANTHROPIC_999",
                AiProviderOption.CUSTOM_OPENAI.name to "custom-SECRET-token-777"
            ),
            modelOverrides = mapOf(AiProviderOption.GEMINI_API.name to "gemini-2.5-pro"),
            customBaseUrl = "https://private.example.com/secret-endpoint",
            geminiApiKeys = listOf(
                GeminiApiKeyEntry(id = "k1", label = "Principal", key = "AIzaMULTI_SECRET_KEY_AAA")
            ),
            activeGeminiKeyId = "k1"
        )
    )

    private val sentinelSecrets = listOf(
        "AIzaSECRET_GEMINI_KEY_987654321",
        "sk-SECRET_OPENAI_KEY_123456789",
        "sk-ant-SECRET_ANTHROPIC_999",
        "custom-SECRET-token-777",
        "AIzaMULTI_SECRET_KEY_AAA",
        "https://private.example.com/secret-endpoint",
        "hl_secret_1"
    )

    @Test
    fun settingsBackupCodec_neverExportsSecretsOrDeviceLocalFlags() {
        val encoded = SettingsBackupCodec.encode(preferencesWithSecrets())
        val obj = JSONObject(encoded)

        SettingsBackupCodec.FORBIDDEN_SECRET_KEYS.forEach { forbidden ->
            assertFalse("Forbidden key '$forbidden' must not be present in exported settings JSON", obj.has(forbidden))
        }
        sentinelSecrets.forEach { secret ->
            assertFalse("Secret value '$secret' must not leak into exported settings JSON", encoded.contains(secret))
        }

        // Non-sensitive user preferences must still be preserved
        assertEquals(ReaderThemeMode.NIGHT.name, obj.getString("themeMode"))
        assertEquals(AppTabPosition.BOTTOM_SHEET_MENU.name, obj.getString("appTabPosition"))
        assertEquals(AppBrandIconStyle.VINYL_STAGE.name, obj.getString("appBrandIconStyle"))
        assertEquals(21.0, obj.getDouble("fontSizeSp"), 0.01)
        assertEquals("English", obj.getString("translationTargetLang"))
    }

    @Test
    fun localBackupAndWebDavPayload_roundTripsSettingsWithoutLeakingSecrets() {
        val settingsJson = SettingsBackupCodec.encode(preferencesWithSecrets())
        val payload = LocalBackupPayload(
            version = LocalBackupPayload.CURRENT_VERSION,
            exportedAtMillis = 1735560000000L,
            appSettingsJson = settingsJson
        )

        val backupJson = LocalBackupEngine.encodeToJson(payload)
        sentinelSecrets.forEach { secret ->
            assertFalse("Secret value '$secret' must not leak into file/WebDAV backup JSON", backupJson.contains(secret))
        }
        val root = JSONObject(backupJson)
        val embeddedSettings = root.getJSONObject("appSettings")
        SettingsBackupCodec.FORBIDDEN_SECRET_KEYS.forEach { forbidden ->
            assertFalse(
                "Forbidden key '$forbidden' must not be present inside backup appSettings",
                embeddedSettings.has(forbidden)
            )
        }

        val decoded = LocalBackupEngine.decodeFromJson(backupJson).getOrThrow()
        assertTrue(SettingsBackupCodec.areEquivalent(settingsJson, decoded.appSettingsJson.orEmpty()))
    }

    @Test
    fun androidAutoBackupRules_excludeWebDavAndAuthCredentialStores() {
        val candidates = listOf("src/main/res/xml", "app/src/main/res/xml")
        val xmlDir = candidates.map(::File).firstOrNull { it.isDirectory }
            ?: error("Could not locate res/xml directory from ${File(".").absolutePath}")

        val backupRules = File(xmlDir, "backup_rules.xml").readText()
        val dataExtractionRules = File(xmlDir, "data_extraction_rules.xml").readText()

        listOf(backupRules, dataExtractionRules).forEach { xml ->
            assertTrue("Safe DataStore prefs should be included", xml.contains("datastore/lumina_reader_prefs.preferences_pb"))
            assertTrue("WebDAV credential prefs must be excluded", xml.contains("""exclude domain="sharedpref" path="glowreader_webdav_sync.xml""""))
            assertTrue("Auth credential prefs must be excluded", xml.contains("""exclude domain="sharedpref" path="glowreader_phonon_auth.xml""""))
        }
        assertTrue(dataExtractionRules.contains("<cloud-backup>"))
        assertTrue(dataExtractionRules.contains("<device-transfer>"))
    }

    @Test
    fun settingsSyncConflictDetection_handlesFirstSignInConcurrentEditsAndRemoteUpdates() {
        val base = SettingsBackupCodec.encode(ReaderPreferences(themeMode = ReaderThemeMode.IVORY, fontSizeSp = 18f))
        val remoteOnlyChanged = SettingsBackupCodec.encode(ReaderPreferences(themeMode = ReaderThemeMode.NIGHT, fontSizeSp = 18f))
        val localAlsoChanged = SettingsBackupCodec.encode(ReaderPreferences(themeMode = ReaderThemeMode.IVORY, fontSizeSp = 22f))

        // Identical JSON (even if schemaVersion differs) -> NO_CHANGE
        val baseWithOtherSchema = JSONObject(base).apply { put("schemaVersion", 2) }.toString()
        assertEquals(
            SettingsBackupCodec.SettingsSyncDecision.NO_CHANGE,
            SettingsBackupCodec.decideSyncAction(
                localJson = base,
                remoteJson = baseWithOtherSchema,
                lastSyncedBaselineJson = null,
                initialRemoteChecked = false
            )
        )

        // First sign-in on a second device with different local vs cloud settings -> PROMPT_CONFLICT
        assertEquals(
            SettingsBackupCodec.SettingsSyncDecision.PROMPT_CONFLICT,
            SettingsBackupCodec.decideSyncAction(
                localJson = localAlsoChanged,
                remoteJson = remoteOnlyChanged,
                lastSyncedBaselineJson = null,
                initialRemoteChecked = false
            )
        )

        // Subsequent remote-only change while local still matches baseline -> APPLY_REMOTE
        assertEquals(
            SettingsBackupCodec.SettingsSyncDecision.APPLY_REMOTE,
            SettingsBackupCodec.decideSyncAction(
                localJson = base,
                remoteJson = remoteOnlyChanged,
                lastSyncedBaselineJson = base,
                initialRemoteChecked = true
            )
        )

        // Concurrent local + remote edits after baseline -> PROMPT_CONFLICT
        assertEquals(
            SettingsBackupCodec.SettingsSyncDecision.PROMPT_CONFLICT,
            SettingsBackupCodec.decideSyncAction(
                localJson = localAlsoChanged,
                remoteJson = remoteOnlyChanged,
                lastSyncedBaselineJson = base,
                initialRemoteChecked = true
            )
        )

        val diff = SettingsBackupCodec.computeDiffSummary(localAlsoChanged, remoteOnlyChanged)
        assertEquals(2, diff.changedCount)
        assertTrue(diff.previewLabels.contains("Tema"))
        assertTrue(diff.previewLabels.contains("Fontes"))
    }

    @Test
    fun mergePayloads_picksNewerSettingsOrNonBlankFallback() {
        val olderJson = SettingsBackupCodec.encode(ReaderPreferences(themeMode = ReaderThemeMode.IVORY))
        val newerJson = SettingsBackupCodec.encode(ReaderPreferences(themeMode = ReaderThemeMode.NIGHT))

        val localOlder = LocalBackupPayload(exportedAtMillis = 1000L, appSettingsJson = olderJson)
        val remoteNewer = LocalBackupPayload(exportedAtMillis = 2000L, appSettingsJson = newerJson)
        assertEquals(newerJson, LocalBackupEngine.mergePayloads(localOlder, remoteNewer).appSettingsJson)

        val remoteMissing = LocalBackupPayload(exportedAtMillis = 3000L, appSettingsJson = null)
        assertEquals(olderJson, LocalBackupEngine.mergePayloads(localOlder, remoteMissing).appSettingsJson)
    }

    @Test
    fun formatByteSize_formatsBytesKilobytesAndMegabytes() {
        assertEquals("0 B", SettingsBackupCodec.formatByteSize(-10L))
        assertEquals("820 B", SettingsBackupCodec.formatByteSize(820L))
        assertTrue(SettingsBackupCodec.formatByteSize(2048L).endsWith("KB"))
        assertTrue(SettingsBackupCodec.formatByteSize(2L * 1024L * 1024L).endsWith("MB"))
    }

    @Test
    fun menuStyleLegacyMapping_andNewCoverThemesAndIconsRoundTripSafely() {
        assertEquals(AppTabPosition.HEADER_DROPDOWN, AppTabPosition.fromPersisted("TOP_BAR"))
        assertEquals(AppTabPosition.SIDE_DRAWER, AppTabPosition.fromPersisted("SIDE_RAIL"))
        assertEquals(AppTabPosition.BOTTOM_SHEET_MENU, AppTabPosition.fromPersisted("BOTTOM_FLOATING_PILL"))
        assertEquals(AppTabPosition.AUTO_BY_LAYOUT, AppTabPosition.fromPersisted("BOTTOM_BAR"))

        val customPrefs = ReaderPreferences(
            themeMode = ReaderThemeMode.BOOK_COVER_EDITORIAL_SLATE,
            appTabPosition = AppTabPosition.COMMAND_HUB,
            appIconPack = AppIconPack.AUDIOBOOK_STUDIO,
            appBrandIconStyle = AppBrandIconStyle.AURORA_CREST
        )
        val encoded = SettingsBackupCodec.encode(customPrefs)
        val obj = JSONObject(encoded)
        assertEquals(ReaderThemeMode.BOOK_COVER_EDITORIAL_SLATE.name, obj.getString("themeMode"))
        assertEquals(AppTabPosition.COMMAND_HUB.name, obj.getString("appTabPosition"))
        assertEquals(AppIconPack.AUDIOBOOK_STUDIO.name, obj.getString("appIconPack"))
        assertEquals(AppBrandIconStyle.AURORA_CREST.name, obj.getString("appBrandIconStyle"))
        SettingsBackupCodec.FORBIDDEN_SECRET_KEYS.forEach { forbidden ->
            assertFalse("Forbidden key '$forbidden' must not appear", obj.has(forbidden))
        }
    }
}

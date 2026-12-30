package com.example.data.local

import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.UiFontOption
import org.json.JSONArray
import org.json.JSONObject

/**
 * Encodes and decodes user preferences for cloud sync and manual backups.
 * Strictly excludes API keys, WebDAV/auth credentials, local book overrides,
 * and cloud-sync toggle flags so restoring on a new device stays safe.
 */
object SettingsBackupCodec {

    const val SCHEMA_VERSION = 1

    fun encode(prefs: ReaderPreferences): String {
        val obj = JSONObject()
        obj.put("schemaVersion", SCHEMA_VERSION)
        // Appearance & layout
        obj.put("themeMode", prefs.themeMode.name)
        obj.put("accentColor", prefs.accentColor.name)
        obj.put("readerLayoutStyle", prefs.readerLayoutStyle.name)
        obj.put("appTabPosition", prefs.appTabPosition.name)
        obj.put("appIconPack", prefs.appIconPack.name)
        obj.put("appBrandIconStyle", prefs.appBrandIconStyle.name)
        obj.put("playerVisualStyle", prefs.playerVisualStyle.name)
        obj.put("libraryLayoutMode", prefs.libraryLayoutMode.name)
        obj.put("libraryGridColumns", prefs.libraryGridColumns.coerceIn(0, 4))
        obj.put("homeTitle", prefs.homeTitle.take(60))
        obj.put("showHeroOnHome", prefs.showHeroOnHome)
        obj.put("showHomeStatsBar", prefs.showHomeStatsBar)
        obj.put("showHomeSearchBar", prefs.showHomeSearchBar)
        obj.put("showHomeFilterChips", prefs.showHomeFilterChips)
        obj.put("homeSectionOrder", JSONArray(prefs.homeSectionOrder.map { it.name }))
        obj.put("customFolders", JSONArray(prefs.customFolders.take(60)))
        obj.put("showProgressOnCovers", prefs.showProgressOnCovers)
        obj.put("uiFontOption", prefs.uiFontOption.name)
        obj.put("uiFontScale", prefs.uiFontScale.toDouble())
        obj.put("uiIconScale", prefs.uiIconScale.toDouble())

        // Typography & reading
        obj.put("fontOption", prefs.fontOption.name)
        obj.put("fontSizeSp", prefs.fontSizeSp.toDouble())
        obj.put("lineHeightMultiplier", prefs.lineHeightMultiplier.toDouble())
        obj.put("letterSpacingSp", prefs.letterSpacingSp.toDouble())
        obj.put("paragraphSpacingDp", prefs.paragraphSpacingDp.toDouble())
        obj.put("horizontalPaddingDp", prefs.horizontalPaddingDp.toDouble())
        obj.put("textAlign", prefs.textAlign.name)
        obj.put("isBoldText", prefs.isBoldText)
        obj.put("hyphenationEnabled", prefs.hyphenationEnabled)
        obj.put("autoScrollSpeed", prefs.autoScrollSpeed.toDouble())
        obj.put("readingMode", prefs.readingMode.name)
        obj.put("tapWordQuickMenuEnabled", prefs.tapWordQuickMenuEnabled)
        obj.put("autoHideTabsOnRead", prefs.autoHideTabsOnRead)
        obj.put("appNavBarCollapsed", prefs.appNavBarCollapsed)
        obj.put("rememberLastLocation", prefs.rememberLastLocation)
        obj.put("keepScreenOnWhileReading", prefs.keepScreenOnWhileReading)
        obj.put("showPageFrame", prefs.showPageFrame)
        obj.put("autoCheckFicsOnStartup", prefs.autoCheckFicsOnStartup)
        obj.put("autoOrganizeOnImport", prefs.autoOrganizeOnImport)
        obj.put("pdfNaturalScrollVertical", prefs.pdfNaturalScrollVertical)
        obj.put("ocrLanguage", prefs.ocrLanguage.take(40))

        // Highlighting
        obj.put("defaultHighlightStyle", prefs.defaultHighlightStyle.name)
        obj.put("highlightOpacity", prefs.highlightOpacity.toDouble())
        val colorsArr = JSONArray()
        prefs.customHighlightColors.take(40).forEach { c ->
            colorsArr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("hex", c.hex)
                }
            )
        }
        obj.put("customHighlightColors", colorsArr)

        // Audiobook & TTS
        obj.put("audioNarrationMode", prefs.audioNarrationMode.name)
        obj.put("audiobookPlayerMode", prefs.audiobookPlayerMode)
        obj.put("audiobookPlayerShowText", prefs.audiobookPlayerShowText)
        obj.put("audiobookPlayerLayout", prefs.audiobookPlayerLayout.name)
        obj.put("showMiniPlayerOutsideReader", prefs.showMiniPlayerOutsideReader)
        obj.put("ttsEnginePackage", prefs.ttsEnginePackage.orEmpty())
        obj.put("ttsVoiceName", prefs.ttsVoiceName.orEmpty())
        obj.put("ttsUseMicrosoftOnline", prefs.ttsUseMicrosoftOnline)
        obj.put("ttsOnlineBackend", prefs.ttsOnlineBackend)
        obj.put("msNarrationVoiceShortName", prefs.msNarrationVoiceShortName)
        obj.put("msDialogueVoiceShortName", prefs.msDialogueVoiceShortName)
        obj.put("ttsDialogueVoiceEnabled", prefs.ttsDialogueVoiceEnabled)
        obj.put("androidDialogueVoiceName", prefs.androidDialogueVoiceName.orEmpty())
        obj.put("ttsNeuralOfflineEnabled", prefs.ttsNeuralOfflineEnabled)
        obj.put("ttsNeuralVoiceId", prefs.ttsNeuralVoiceId)
        obj.put("ttsNeuralDialogueVoiceId", prefs.ttsNeuralDialogueVoiceId.orEmpty())
        obj.put("ttsSpeechRate", prefs.ttsSpeechRate.toDouble())
        obj.put("ttsPitch", prefs.ttsPitch.toDouble())
        obj.put("ttsVoiceQuality", prefs.ttsVoiceQuality.name)
        obj.put("ttsExpressiveness", prefs.ttsExpressiveness.name)
        obj.put("ttsSentencePauseMs", prefs.ttsSentencePauseMs)
        obj.put("ttsPreloadChapters", prefs.ttsPreloadChapters)
        obj.put("ttsPrefetchThreads", prefs.ttsPrefetchThreads)
        obj.put("ttsReadFiguresAndTables", prefs.ttsReadFiguresAndTables)
        obj.put("ttsFocusLockAutoEnabled", prefs.ttsFocusLockAutoEnabled)
        obj.put("ttsFocusLockTimeoutSec", prefs.ttsFocusLockTimeoutSec)
        obj.put("ttsFocusLockDimScreen", prefs.ttsFocusLockDimScreen)
        obj.put("offlineAudioRetentionDays", prefs.offlineAudioRetentionDays)
        obj.put("preferLiveVoiceOnMismatch", prefs.preferLiveVoiceOnMismatch)
        obj.put("ttsNotificationEnabled", prefs.ttsNotificationEnabled)
        val rulesArr = JSONArray()
        prefs.pronunciationRules.take(200).forEach { r ->
            rulesArr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("original", r.original)
                    put("replacement", r.replacement)
                    put("matchCase", r.matchCase)
                }
            )
        }
        obj.put("pronunciationRules", rulesArr)
        obj.put("skippedTtsWords", JSONArray(prefs.skippedTtsWords.take(200)))

        // Translation & bilingual & language learning
        obj.put("translationTargetLang", prefs.translationTargetLang.take(40))
        obj.put("translationDisplayMode", prefs.translationDisplayMode.name)
        obj.put("preferredTranslatorEngine", prefs.preferredTranslatorEngine.take(32))
        obj.put("preferredWordTranslatorEngine", prefs.preferredWordTranslatorEngine.take(32))
        obj.put("preferredDictionarySource", prefs.preferredDictionarySource.take(32))
        obj.put("bilingualAutoVoice", prefs.bilingualAutoVoice)
        obj.put("translatedMsVoiceShortName", prefs.translatedMsVoiceShortName)
        obj.put("translatedAndroidVoiceName", prefs.translatedAndroidVoiceName)
        obj.put("translatedNeuralVoiceId", prefs.translatedNeuralVoiceId)
        obj.put("translatedDialogueVoiceEnabled", prefs.translatedDialogueVoiceEnabled)
        obj.put("translatedMsDialogueVoiceShortName", prefs.translatedMsDialogueVoiceShortName)
        obj.put("translatedAndroidDialogueVoiceName", prefs.translatedAndroidDialogueVoiceName)
        obj.put("translatedNeuralDialogueVoiceId", prefs.translatedNeuralDialogueVoiceId)
        obj.put("languageHideTranslationUntilTap", prefs.languageHideTranslationUntilTap)
        obj.put("languageShadowingPauseMs", prefs.languageShadowingPauseMs)
        obj.put("languageOriginalSpeechRateMul", prefs.languageOriginalSpeechRateMul.toDouble())
        obj.put("languageTranslationSpeechRateMul", prefs.languageTranslationSpeechRateMul.toDouble())
        obj.put("languageBilingualCyclePattern", prefs.languageBilingualCyclePattern)
        obj.put("languageSentenceRepeatCount", prefs.languageSentenceRepeatCount)
        obj.put("languageHighlightSavedWords", prefs.languageHighlightSavedWords)

        // Reading goals
        obj.put("readingDailyGoalMinutes", prefs.readingDailyGoalMinutes.coerceIn(5, 360))
        obj.put("readingDailyGoalChapters", prefs.readingDailyGoalChapters.coerceIn(1, 30))
        obj.put("readingGoalUnit", if (prefs.readingGoalUnit.equals("CHAPTERS", ignoreCase = true)) "CHAPTERS" else "MINUTES")
        obj.put("readingRestDaysMask", prefs.readingRestDaysMask and 0b1111111)
        obj.put("readingRestDateKeys", JSONArray(prefs.readingRestDateKeys.sorted().take(366)))
        obj.put("annualReadingGoalBooks", prefs.annualReadingGoalBooks.coerceIn(1, 365))

        return obj.toString()
    }

    fun parse(rawJson: String): JSONObject? {
        val trimmed = rawJson.trim()
        if (trimmed.length < 2 || trimmed.length > 65536) return null
        return runCatching { JSONObject(trimmed) }.getOrNull()
    }

    /**
     * Explicit security contract of keys that must NEVER appear in exported or synced settings JSON.
     */
    val FORBIDDEN_SECRET_KEYS: Set<String> = setOf(
        "aiSettings",
        "geminiApiKey",
        "geminiApiKeys",
        "openAiApiKey",
        "anthropicApiKey",
        "customApiKey",
        "customBaseUrl",
        "apiKey",
        "apiKeys",
        "password",
        "webDavPassword",
        "webDavUsername",
        "webDavServerUrl",
        "authToken",
        "accessToken",
        "refreshToken",
        "idToken",
        "token",
        "secret",
        "cloudSyncBooksEnabled",
        "cloudSyncProgressEnabled",
        "cloudSyncHighlightsEnabled",
        "cloudSyncHistoryEnabled",
        "cloudSyncSettingsEnabled",
        "lastListenedPositions",
        "bookVoiceProfiles",
        "underlineHighlightIds"
    )

    data class SettingsSyncDiffSummary(
        val changedCount: Int,
        val previewLabels: List<String>
    )

    data class LastBackupInfo(
        val timestampMillis: Long,
        val sizeBytes: Long,
        val channel: String
    )

    data class PendingSettingsConflict(
        val localJson: String,
        val remoteJson: String,
        val remoteUpdatedAtMillis: Long,
        val localSizeBytes: Long,
        val remoteSizeBytes: Long,
        val diffSummary: SettingsSyncDiffSummary
    )

    enum class ConflictChoice {
        KEEP_LOCAL,
        USE_CLOUD
    }

    enum class SettingsSyncDecision {
        NO_CHANGE,
        APPLY_REMOTE,
        PROMPT_CONFLICT
    }

    fun areEquivalent(jsonA: String, jsonB: String): Boolean {
        val a = parse(jsonA) ?: return jsonA.trim() == jsonB.trim()
        val b = parse(jsonB) ?: return jsonA.trim() == jsonB.trim()
        val keys = linkedSetOf<String>()
        a.keys().forEach { if (it != "schemaVersion") keys.add(it) }
        b.keys().forEach { if (it != "schemaVersion") keys.add(it) }
        return keys.all { key ->
            val va = if (a.has(key)) a.opt(key)?.toString() else null
            val vb = if (b.has(key)) b.opt(key)?.toString() else null
            va == vb
        }
    }

    fun computeDiffSummary(localJson: String, remoteJson: String): SettingsSyncDiffSummary {
        val local = parse(localJson) ?: return SettingsSyncDiffSummary(0, emptyList())
        val remote = parse(remoteJson) ?: return SettingsSyncDiffSummary(0, emptyList())
        val keys = linkedSetOf<String>()
        local.keys().forEach { if (it != "schemaVersion") keys.add(it) }
        remote.keys().forEach { if (it != "schemaVersion") keys.add(it) }

        var changedCount = 0
        val categoryLabels = linkedSetOf<String>()
        for (key in keys) {
            val va = if (local.has(key)) local.opt(key)?.toString() else null
            val vb = if (remote.has(key)) remote.opt(key)?.toString() else null
            if (va != vb) {
                changedCount++
                categoryLabels.add(friendlyCategoryForKey(key))
            }
        }
        return SettingsSyncDiffSummary(
            changedCount = changedCount,
            previewLabels = categoryLabels.take(4)
        )
    }

    fun decideSyncAction(
        localJson: String,
        remoteJson: String,
        lastSyncedBaselineJson: String?,
        initialRemoteChecked: Boolean
    ): SettingsSyncDecision {
        if (remoteJson.isBlank()) return SettingsSyncDecision.NO_CHANGE
        if (areEquivalent(localJson, remoteJson)) return SettingsSyncDecision.NO_CHANGE
        if (!initialRemoteChecked && lastSyncedBaselineJson == null) {
            return SettingsSyncDecision.PROMPT_CONFLICT
        }
        if (lastSyncedBaselineJson != null && !areEquivalent(localJson, lastSyncedBaselineJson)) {
            return SettingsSyncDecision.PROMPT_CONFLICT
        }
        return SettingsSyncDecision.APPLY_REMOTE
    }

    fun formatByteSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format("%.1f KB", safe / 1024.0)
            else -> String.format("%.1f MB", safe / (1024.0 * 1024.0))
        }
    }

    private fun friendlyCategoryForKey(key: String): String = when {
        key.startsWith("theme") || key.startsWith("accent") || key.startsWith("appIcon") || key.startsWith("appBrandIcon") || key == "showPageFrame" -> "Tema"
        key.startsWith("appTab") || key == "appNavBarCollapsed" || key == "autoHideTabsOnRead" || key.startsWith("library") || key.startsWith("home") || key.startsWith("showHome") || key == "showHeroOnHome" || key == "showProgressOnCovers" -> "Layout"
        key.startsWith("font") || key.startsWith("uiFont") || key.startsWith("uiIcon") || key in setOf("lineHeightMultiplier", "letterSpacingSp", "paragraphSpacingDp", "horizontalPaddingDp", "textAlign", "isBoldText", "hyphenationEnabled") -> "Fontes"
        key.startsWith("tts") || key.startsWith("ms") || key.startsWith("androidDialogue") || key.startsWith("audio") || key == "pronunciationRules" || key == "skippedTtsWords" || key == "offlineAudioRetentionDays" || key == "preferLiveVoiceOnMismatch" || key == "showMiniPlayerOutsideReader" -> "Voz e áudio"
        key.startsWith("translation") || key.startsWith("translated") || key.startsWith("bilingual") || key.startsWith("language") || key.startsWith("preferredTranslator") || key.startsWith("preferredWord") || key == "preferredDictionarySource" -> "Tradução e idiomas"
        key.startsWith("reading") || key == "annualReadingGoalBooks" -> "Metas"
        key.contains("Highlight") || key == "customHighlightColors" -> "Destaques"
        else -> "Leitura"
    }

    fun safeEnumName(obj: JSONObject, key: String, validNames: Set<String>): String? {
        if (!obj.has(key)) return null
        val value = obj.optString(key).trim()
        return value.takeIf { it in validNames }
    }

    fun safeStringList(obj: JSONObject, key: String, maxItems: Int = 200): List<String>? {
        val arr = obj.optJSONArray(key) ?: return null
        return buildList {
            for (i in 0 until minOf(arr.length(), maxItems)) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    fun safeFloat(obj: JSONObject, key: String, min: Float, max: Float): Float? {
        if (!obj.has(key)) return null
        val v = obj.optDouble(key, Double.NaN)
        if (v.isNaN() || v.isInfinite()) return null
        return v.toFloat().coerceIn(min, max)
    }

    val themeModeNames: Set<String> = ReaderThemeMode.entries.map { it.name }.toSet()
    val accentColorNames: Set<String> = AccentColorOption.entries.map { it.name }.toSet()
    val layoutStyleNames: Set<String> = ReaderLayoutStyle.entries.map { it.name }.toSet()
    val tabPositionNames: Set<String> = AppTabPosition.entries.map { it.name }.toSet()
    val iconPackNames: Set<String> = AppIconPack.entries.map { it.name }.toSet()
    val brandIconStyleNames: Set<String> = AppBrandIconStyle.entries.map { it.name }.toSet()
    val playerStyleNames: Set<String> = PlayerVisualStyle.entries.map { it.name }.toSet()
    val libraryLayoutNames: Set<String> = LibraryLayoutMode.entries.map { it.name }.toSet()
    val uiFontNames: Set<String> = UiFontOption.entries.map { it.name }.toSet()
    val readerFontNames: Set<String> = ReaderFontOption.entries.map { it.name }.toSet()
    val textAlignNames: Set<String> = ReaderTextAlign.entries.map { it.name }.toSet()
    val readingModeNames: Set<String> = ReaderReadingMode.entries.map { it.name }.toSet()
    val narrationModeNames: Set<String> = AudioNarrationMode.entries.map { it.name }.toSet()
    val displayModeNames: Set<String> = TranslationDisplayMode.entries.map { it.name }.toSet()
    val audiobookLayoutNames: Set<String> = AudiobookPlayerLayout.entries.map { it.name }.toSet()
    val highlightStyleNames: Set<String> = HighlightMarkStyle.entries.map { it.name }.toSet()
    val voiceQualityNames: Set<String> = TtsVoiceQuality.entries.map { it.name }.toSet()
    val expressivenessNames: Set<String> = TtsExpressiveness.entries.map { it.name }.toSet()
    val homeSectionNames: Set<String> = HomeSectionType.entries.map { it.name }.toSet()
}

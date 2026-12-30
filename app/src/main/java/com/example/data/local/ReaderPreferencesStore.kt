package com.example.data.local

import android.content.Context
import androidx.compose.ui.text.style.TextAlign
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.CustomHighlightColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.UiFontOption
import com.example.ui.theme.safeFiniteCoerced
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.readerDataStore by preferencesDataStore(
    name = "lumina_reader_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class ReaderTextAlign(val labelPt: String, val composeAlign: TextAlign) {
    START("Esquerda", TextAlign.Start),
    JUSTIFY("Justificado", TextAlign.Justify),
    CENTER("Centralizado", TextAlign.Center)
}

enum class AudioNarrationMode(val labelPt: String, val shortLabel: String) {
    ORIGINAL("Apenas Original", "Original"),
    TRANSLATION("Apenas Tradução", "Tradução"),
    BOTH("Ambos (Original + Tradução)", "Ambos");

    fun toDisplayMode(): TranslationDisplayMode = when (this) {
        ORIGINAL -> TranslationDisplayMode.ORIGINAL
        TRANSLATION -> TranslationDisplayMode.TRANSLATED
        BOTH -> TranslationDisplayMode.BILINGUAL
    }
}

enum class TranslationDisplayMode(val labelPt: String, val shortLabel: String) {
    ORIGINAL("Apenas Original", "Original"),
    BILINGUAL("Original + Tradução", "Bilíngue"),
    TRANSLATED("Apenas Tradução", "Tradução");

    fun toNarrationMode(): AudioNarrationMode = when (this) {
        ORIGINAL -> AudioNarrationMode.ORIGINAL
        BILINGUAL -> AudioNarrationMode.BOTH
        TRANSLATED -> AudioNarrationMode.TRANSLATION
    }
}

fun resolveEffectiveTranslationDisplayMode(
    prefDisplayMode: TranslationDisplayMode,
    showTranslatedChapter: Boolean = false
): TranslationDisplayMode = when (prefDisplayMode) {
    TranslationDisplayMode.BILINGUAL -> TranslationDisplayMode.BILINGUAL
    TranslationDisplayMode.TRANSLATED -> TranslationDisplayMode.TRANSLATED
    // Explicit ORIGINAL disables translation view even if a stale flag was still true during async emission.
    TranslationDisplayMode.ORIGINAL -> TranslationDisplayMode.ORIGINAL
}

enum class OfflineAudioDownloadMode(
    val labelPt: String,
    val shortLabel: String,
    val fileSuffix: String
) {
    ORIGINAL("Original", "Original", ""),
    TRANSLATION("Tradução", "Tradução", "_trans"),
    BILINGUAL("Bilíngue", "Bilíngue", "_bilingual"),
    HIGHLIGHTED_SNIPPET("Destaque", "Destaque", "_highlight")
}

enum class ReaderReadingMode(val labelPt: String, val descriptionPt: String) {
    BY_CHAPTER("Por Capítulo", "Lê um capítulo de cada vez com botões de avançar"),
    CONTINUOUS_VERTICAL("Vertical Contínuo", "Todo o livro em rolagem vertical contínua")
}

enum class ReaderLayoutStyle(val labelPt: String, val descriptionPt: String) {
    GLOW_GLASS("Glow Translúcido", "Cartões vítreos com menu 3 traços elegante e aura neon"),
    EDITORIAL("Editorial Clássico", "Página literária limpa com gaveta lateral e contorno fino"),
    COMPACT_FOCUS("Foco Imersivo", "Superfícies enxutas, menu compacto e espaço máximo"),
    FLOATING_CAPSULE("Cápsula Flutuante", "Painel inferior rápido e player em ilhas arredondadas"),
    TOP_COMMAND("Comando Central", "Central em grade com blocos visuais e player cyber"),
    SIDE_DOCK("Gaveta Lateral", "Menu lateral deslizante liberando altura total da tela"),
    ZEN_TOP_TABS("Zen Minimalista", "Menu leve nos 3 traços com pontos de brilho e traço fino"),
    RETRO_BOOKSHOP("Livraria & Áudio", "Marcadores clássicos, folha rápida e player circular"),
    BENTO_MODULAR("Bento Modular", "Grade geométrica nítida com central modular e glow suave"),
    MAGAZINE_FOLIO("Revista Editorial", "Cabeçalho editorial limpo com gaveta e cantos clássicos"),
    NEON_DECK("Deck Futurista", "Central em grade tech com ícones geométricos e equalizer"),
    STUDIO_MINIMAL("Estúdio Aéreo", "Visual limpo espaçado com folha inferior e contornos")
}

enum class LibraryLayoutMode(val labelPt: String, val descriptionPt: String = "") {
    GRID("Grelha Clássica", "Capas organizadas em grade equilibrada"),
    BOOKSHELF_3D("Estante 3D", "Prateleiras com apoio visual para vários livros por fileira"),
    BENTO_MOSAIC("Mosaico Bento", "Blocos assimétricos alternando destaque e pares"),
    CAROUSEL_SHOWCASE("Vitrine Carrossel", "Capas grandes deslizantes com foco central"),
    POSTER_GALLERY("Galeria Pôsteres", "Cartazes verticais de capa cheia e bordas limpas"),
    MINI_GRID("Grade Compacta", "Capas pequenas em múltiplas colunas com menu rápido"),
    WATERFALL_STAGGERED("Cascata Dinâmica", "Capas com alturas alternadas e ritmo visual"),
    NEON_CYBER("Grade Neon Cyber", "Capas verticais com bordas luminosas e destaque de cor"),
    SPLIT_FEATURE("Destaque Dividido", "Livro principal em destaque dividido e sequência")
}

enum class HomeSectionType(val labelPt: String) {
    HERO("Cartão Destaque"),
    STATS("Painel Resumo"),
    SEARCH("Barra de Busca"),
    FILTERS("Filtros Coleção"),
    BOOKS("Estante de Livros")
}

enum class AudiobookPlayerLayout(val labelPt: String, val descriptionPt: String) {
    VINYL_STUDIO("Vinil & Capa", "Disco giratório com capa iluminada e controles de estúdio"),
    LYRIC_STAGE("Palco Letras", "Destaque grande no texto sincronizado em estilo letras"),
    WAVE_SPECTRUM("Espectro Neon", "Onda sonora animada com barra de progresso energética"),
    MINIMAL_ZEN("Zen Minimalista", "Visual limpo e calmo com foco em voz e progresso"),
    CAR_DRIVE("Modo Direção", "Botões ampliados de toque rápido para ouvir em movimento")
}

enum class TtsVoiceQuality(
    val labelPt: String,
    val descriptionPt: String,
    val clauseMaxChars: Int
) {
    FAST("Rápida", "Baixa latência e resposta rápida", 360),
    BALANCED("Equilibrada", "Equilíbrio entre naturalidade e agilidade", 240),
    HIGH("Alta", "Máxima nitidez e fidelidade acústica", 190)
}

enum class TtsExpressiveness(
    val labelPt: String,
    val descriptionPt: String,
    val piperNoiseScale: Float,
    val piperNoiseScaleW: Float,
    val silenceScaleMul: Float
) {
    MODERATE("Moderada", "Leitura calma e contínua", 0.48f, 0.62f, 1.15f),
    DEFAULT("Padrão", "Entonação natural equilibrada", 0.667f, 0.80f, 1.0f),
    EXPRESSIVE("Expressiva", "Ênfase dramática nas frases", 0.82f, 0.94f, 0.85f),
    MAXIMUM("Máxima", "Prosódia intensa para ficção e diálogos", 0.96f, 1.08f, 0.72f)
}

data class PronunciationRule(
    val id: String,
    val original: String,
    val replacement: String,
    val matchCase: Boolean = false
)

data class BookListenedPosition(
    val bookId: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val updatedAtMillis: Long
)

data class BookVoiceProfile(
    val bookId: String,
    val ttsUseMicrosoftOnline: Boolean,
    val ttsOnlineBackend: String = "RUST",
    val ttsEnginePackage: String? = null,
    val ttsVoiceName: String? = null,
    val msNarrationVoiceShortName: String = "pt-BR-FranciscaNeural",
    val msDialogueVoiceShortName: String = "pt-BR-AntonioNeural",
    val ttsDialogueVoiceEnabled: Boolean = false,
    val androidDialogueVoiceName: String? = null,
    val ttsNeuralOfflineEnabled: Boolean = false,
    val ttsNeuralVoiceId: String = "paradee:pf_dora",
    val ttsNeuralDialogueVoiceId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class AiProviderOption(
    val labelPt: String,
    val shortLabel: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val requiresApiKey: Boolean,
    val keyHint: String
) {
    NONE(
        labelPt = "Nenhum provedor selecionado (Escolher)",
        shortLabel = "Escolher IA",
        defaultModel = "",
        defaultBaseUrl = "",
        requiresApiKey = false,
        keyHint = "Selecione um provedor acima"
    ),
    FIREBASE_GEMINI(
        labelPt = "Gemini Integrado (Sem chave)",
        shortLabel = "Gemini App",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "",
        requiresApiKey = false,
        keyHint = "Sem chave necessária"
    ),
    GEMINI_API(
        labelPt = "Google Gemini (Chave Própria)",
        shortLabel = "Gemini API",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        requiresApiKey = true,
        keyHint = "AIza..."
    ),
    OPENAI(
        labelPt = "OpenAI (ChatGPT)",
        shortLabel = "OpenAI",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1",
        requiresApiKey = true,
        keyHint = "sk-..."
    ),
    ANTHROPIC(
        labelPt = "Anthropic (Claude)",
        shortLabel = "Claude",
        defaultModel = "claude-3-5-sonnet-latest",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        requiresApiKey = true,
        keyHint = "sk-ant-..."
    ),
    OPENROUTER(
        labelPt = "OpenRouter (Multi-Modelos)",
        shortLabel = "OpenRouter",
        defaultModel = "openrouter/auto",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        requiresApiKey = true,
        keyHint = "sk-or-..."
    ),
    GROQ(
        labelPt = "Groq (Alta Velocidade)",
        shortLabel = "Groq",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        requiresApiKey = true,
        keyHint = "gsk_..."
    ),
    CUSTOM_OPENAI(
        labelPt = "Servidor Compatível OpenAI",
        shortLabel = "Custom",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1",
        requiresApiKey = false,
        keyHint = "Chave API (opcional)"
    )
}

data class GeminiApiKeyEntry(
    val id: String,
    val label: String,
    val key: String
) {
    fun maskedKey(): String {
        val clean = key.trim()
        return if (clean.length > 4) "...${clean.takeLast(4)}" else "••••"
    }
}

data class UserAiSettings(
    val provider: AiProviderOption = AiProviderOption.NONE,
    val apiKeys: Map<String, String> = emptyMap(),
    val modelOverrides: Map<String, String> = emptyMap(),
    val customBaseUrl: String = "",
    val geminiApiKeys: List<GeminiApiKeyEntry> = emptyList(),
    val activeGeminiKeyId: String = ""
) {
    fun resolvedGeminiKeys(): List<GeminiApiKeyEntry> {
        val cleaned = geminiApiKeys
            .mapNotNull { entry ->
                val cleanKey = entry.key.trim()
                if (cleanKey.isEmpty()) null else entry.copy(
                    label = entry.label.trim().ifBlank { "Chave Gemini" },
                    key = cleanKey
                )
            }
            .distinctBy { it.id }
        val baseList = if (cleaned.isNotEmpty()) {
            cleaned
        } else {
            val legacy = apiKeys[AiProviderOption.GEMINI_API.name]?.trim().orEmpty()
            if (legacy.isNotEmpty()) {
                listOf(
                    GeminiApiKeyEntry(
                        id = "legacy_gemini",
                        label = "Chave Principal",
                        key = legacy
                    )
                )
            } else {
                emptyList()
            }
        }
        if (baseList.size <= 1) return baseList
        val activeIdx = baseList.indexOfFirst { it.id == activeGeminiKeyId }
        if (activeIdx <= 0) return baseList
        return buildList(baseList.size) {
            add(baseList[activeIdx])
            baseList.forEachIndexed { idx, entry ->
                if (idx != activeIdx) add(entry)
            }
        }
    }

    fun activeGeminiEntry(): GeminiApiKeyEntry? = resolvedGeminiKeys().firstOrNull()

    fun apiKeyFor(target: AiProviderOption = provider): String =
        if (target == AiProviderOption.GEMINI_API) {
            activeGeminiEntry()?.key?.trim().orEmpty()
        } else {
            apiKeys[target.name].orEmpty().trim()
        }

    fun modelFor(target: AiProviderOption = provider): String =
        modelOverrides[target.name]?.trim()?.takeIf { it.isNotEmpty() } ?: target.defaultModel

    fun baseUrlFor(target: AiProviderOption = provider): String =
        if (target == AiProviderOption.CUSTOM_OPENAI) {
            customBaseUrl.trim().ifBlank { target.defaultBaseUrl }.trimEnd('/')
        } else {
            target.defaultBaseUrl.trimEnd('/')
        }
}

data class ReaderPreferences(
    val themeMode: ReaderThemeMode = ReaderThemeMode.AURORA_GLOW,
    val accentColor: AccentColorOption = AccentColorOption.THEME_DEFAULT,
    val fontOption: ReaderFontOption = ReaderFontOption.LITERATA,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.55f,
    val letterSpacingSp: Float = 0f,
    val paragraphSpacingDp: Float = 14f,
    val horizontalPaddingDp: Float = 22f,
    val textAlign: ReaderTextAlign = ReaderTextAlign.JUSTIFY,
    val isBoldText: Boolean = false,
    val hyphenationEnabled: Boolean = false,
    val autoScrollSpeed: Float = 1.0f,
    val audioNarrationMode: AudioNarrationMode = AudioNarrationMode.ORIGINAL,
    val translationDisplayMode: TranslationDisplayMode = TranslationDisplayMode.ORIGINAL,
    val readingMode: ReaderReadingMode = ReaderReadingMode.BY_CHAPTER,
    val readerLayoutStyle: ReaderLayoutStyle = ReaderLayoutStyle.GLOW_GLASS,
    val appTabPosition: AppTabPosition = AppTabPosition.AUTO_BY_LAYOUT,
    val appIconPack: AppIconPack = AppIconPack.AUTO_BY_LAYOUT,
    val appBrandIconStyle: AppBrandIconStyle = AppBrandIconStyle.AURA_DUO,
    val playerVisualStyle: PlayerVisualStyle = PlayerVisualStyle.AUTO_BY_LAYOUT,
    val libraryLayoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    val libraryGridColumns: Int = 0,
    val homeTitle: String = "GlowReader",
    val showHeroOnHome: Boolean = true,
    val showHomeStatsBar: Boolean = true,
    val showHomeSearchBar: Boolean = true,
    val showHomeFilterChips: Boolean = true,
    val homeSectionOrder: List<HomeSectionType> = HomeSectionType.entries,
    val customFolders: List<String> = emptyList(),
    val showProgressOnCovers: Boolean = true,
    val audiobookPlayerMode: Boolean = false,
    val audiobookPlayerShowText: Boolean = true,
    val audiobookPlayerLayout: AudiobookPlayerLayout = AudiobookPlayerLayout.VINYL_STUDIO,
    val showMiniPlayerOutsideReader: Boolean = true,
    val tapWordQuickMenuEnabled: Boolean = false,
    val autoHideTabsOnRead: Boolean = false,
    val appNavBarCollapsed: Boolean = false,
    val rememberLastLocation: Boolean = false,
    val lastAppTab: String = "LIBRARY",
    val lastBookId: String? = null,
    val keepScreenOnWhileReading: Boolean = false,
    val showPageFrame: Boolean = false,
    val underlineHighlightIds: Set<String> = emptySet(),
    val highlightMarkStyles: Map<String, HighlightMarkStyle> = emptyMap(),
    val defaultHighlightStyle: HighlightMarkStyle = HighlightMarkStyle.FILL,
    val highlightOpacity: Float = 0.78f,
    val customHighlightColors: List<CustomHighlightColor> = emptyList(),
    val ttsEnginePackage: String? = null,
    val ttsVoiceName: String? = null,
    val ttsUseMicrosoftOnline: Boolean = false,
    val ttsOnlineBackend: String = "RUST",
    val msNarrationVoiceShortName: String = "pt-BR-FranciscaNeural",
    val msDialogueVoiceShortName: String = "pt-BR-AntonioNeural",
    val ttsDialogueVoiceEnabled: Boolean = false,
    val androidDialogueVoiceName: String? = null,
    val ttsNeuralOfflineEnabled: Boolean = false,
    val ttsNeuralVoiceId: String = "paradee:pf_dora",
    val ttsNeuralDialogueVoiceId: String? = null,
    val uiFontOption: UiFontOption = UiFontOption.SYSTEM_DEFAULT,
    val uiFontScale: Float = 1.0f,
    val uiIconScale: Float = 1.0f,
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val ttsVoiceQuality: TtsVoiceQuality = TtsVoiceQuality.BALANCED,
    val ttsExpressiveness: TtsExpressiveness = TtsExpressiveness.DEFAULT,
    val ttsSentencePauseMs: Int = 160,
    val ttsPreloadChapters: Boolean = true,
    val ttsPrefetchThreads: Int = 0,
    val ttsReadFiguresAndTables: Boolean = true,
    val ttsFocusLockAutoEnabled: Boolean = false,
    val ttsFocusLockTimeoutSec: Int = 15,
    val ttsFocusLockDimScreen: Boolean = true,
    val offlineAudioRetentionDays: Int = 0,
    val preferLiveVoiceOnMismatch: Boolean = true,
    val translationTargetLang: String = "Português",
    val pronunciationRules: List<PronunciationRule> = emptyList(),
    val ttsNotificationEnabled: Boolean = true,
    val autoCheckFicsOnStartup: Boolean = true,
    val autoOrganizeOnImport: Boolean = false,
    val pdfNaturalScrollVertical: Boolean = true,
    val ocrLanguage: String = "Português",
    val preferredTranslatorEngine: String = "AUTO",
    val preferredWordTranslatorEngine: String = "AUTO",
    val preferredDictionarySource: String = "AUTO",
    val bilingualAutoVoice: Boolean = true,
    val translatedMsVoiceShortName: String = "",
    val translatedAndroidVoiceName: String = "",
    val translatedNeuralVoiceId: String = "",
    val translatedDialogueVoiceEnabled: Boolean = false,
    val translatedMsDialogueVoiceShortName: String = "",
    val translatedAndroidDialogueVoiceName: String = "",
    val translatedNeuralDialogueVoiceId: String = "",
    val languageHideTranslationUntilTap: Boolean = false,
    val languageShadowingPauseMs: Int = 0,
    val languageOriginalSpeechRateMul: Float = 1.0f,
    val languageTranslationSpeechRateMul: Float = 1.0f,
    val languageBilingualCyclePattern: String = "ORIG_TRANS",
    val languageSentenceRepeatCount: Int = 1,
    val languageHighlightSavedWords: Boolean = true,
    val skippedTtsWords: List<String> = emptyList(),
    val cloudSyncBooksEnabled: Boolean = true,
    val cloudSyncProgressEnabled: Boolean = true,
    val cloudSyncHighlightsEnabled: Boolean = true,
    val cloudSyncHistoryEnabled: Boolean = true,
    val cloudSyncSettingsEnabled: Boolean = true,
    val readingDailyGoalMinutes: Int = 20,
    val readingDailyGoalChapters: Int = 1,
    val readingGoalUnit: String = "MINUTES",
    val readingRestDaysMask: Int = 0,
    val readingRestDateKeys: Set<String> = emptySet(),
    val annualReadingGoalBooks: Int = 12,
    val aiSettings: UserAiSettings = UserAiSettings(),
    val lastListenedPositions: Map<String, BookListenedPosition> = emptyMap(),
    val bookVoiceProfiles: Map<String, BookVoiceProfile> = emptyMap()
) {
    fun markStyleFor(highlightId: String): HighlightMarkStyle {
        highlightMarkStyles[highlightId]?.let { return it }
        return if (highlightId in underlineHighlightIds) HighlightMarkStyle.UNDERLINE else HighlightMarkStyle.FILL
    }
}

class ReaderPreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val FONT_OPTION = stringPreferencesKey("font_option")
        val FONT_SIZE = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height_mult")
        val LETTER_SPACING = floatPreferencesKey("letter_spacing_sp")
        val PARAGRAPH_SPACING = floatPreferencesKey("paragraph_spacing_dp")
        val HORIZONTAL_PADDING = floatPreferencesKey("horizontal_padding_dp")
        val TEXT_ALIGN = stringPreferencesKey("text_align")
        val BOLD_TEXT = booleanPreferencesKey("is_bold_text")
        val HYPHENATION_ENABLED = booleanPreferencesKey("hyphenation_enabled")
        val AUTOSCROLL_SPEED = floatPreferencesKey("autoscroll_speed")
        val NARRATION_MODE = stringPreferencesKey("audio_narration_mode")
        val READING_MODE = stringPreferencesKey("reading_mode")
        val READER_LAYOUT_STYLE = stringPreferencesKey("reader_layout_style")
        val APP_TAB_POSITION = stringPreferencesKey("app_tab_position")
        val APP_ICON_PACK = stringPreferencesKey("app_icon_pack")
        val APP_BRAND_ICON_STYLE = stringPreferencesKey("app_brand_icon_style")
        val PLAYER_VISUAL_STYLE = stringPreferencesKey("player_visual_style")
        val LIBRARY_LAYOUT_MODE = stringPreferencesKey("library_layout_mode")
        val LIBRARY_GRID_COLUMNS = intPreferencesKey("library_grid_columns")
        val HOME_TITLE = stringPreferencesKey("home_title")
        val SHOW_HERO_ON_HOME = booleanPreferencesKey("show_hero_on_home")
        val SHOW_HOME_STATS_BAR = booleanPreferencesKey("show_home_stats_bar")
        val SHOW_HOME_SEARCH_BAR = booleanPreferencesKey("show_home_search_bar")
        val SHOW_HOME_FILTER_CHIPS = booleanPreferencesKey("show_home_filter_chips")
        val HOME_SECTION_ORDER = stringPreferencesKey("home_section_order")
        val SHOW_PROGRESS_ON_COVERS = booleanPreferencesKey("show_progress_on_covers")
        val AUDIOBOOK_PLAYER_MODE = booleanPreferencesKey("audiobook_player_mode")
        val AUDIOBOOK_PLAYER_SHOW_TEXT = booleanPreferencesKey("audiobook_player_show_text")
        val AUDIOBOOK_PLAYER_LAYOUT = stringPreferencesKey("audiobook_player_layout")
        val SHOW_MINI_PLAYER_OUTSIDE_READER = booleanPreferencesKey("show_mini_player_outside_reader")
        val TAP_WORD_QUICK_MENU = booleanPreferencesKey("tap_word_quick_menu_enabled")
        val AUTO_HIDE_TABS_ON_READ = booleanPreferencesKey("auto_hide_tabs_on_read")
        val APP_NAV_BAR_COLLAPSED = booleanPreferencesKey("app_nav_bar_collapsed")
        val REMEMBER_LAST_LOCATION = booleanPreferencesKey("remember_last_location")
        val LAST_APP_TAB = stringPreferencesKey("last_app_tab")
        val LAST_BOOK_ID = stringPreferencesKey("last_book_id")
        val KEEP_SCREEN_ON_WHILE_READING = booleanPreferencesKey("keep_screen_on_while_reading")
        val SHOW_PAGE_FRAME = booleanPreferencesKey("show_page_frame")
        val UNDERLINE_IDS = stringSetPreferencesKey("underline_highlight_ids")
        val HIGHLIGHT_MARK_STYLES = stringPreferencesKey("highlight_mark_styles_json")
        val DEFAULT_HIGHLIGHT_STYLE = stringPreferencesKey("default_highlight_style")
        val HIGHLIGHT_OPACITY = floatPreferencesKey("highlight_opacity")
        val CUSTOM_HIGHLIGHT_COLORS = stringPreferencesKey("custom_highlight_colors_json")
        val TTS_ENGINE = stringPreferencesKey("tts_engine_pkg")
        val TTS_VOICE = stringPreferencesKey("tts_voice_name")
        val TTS_USE_MICROSOFT_ONLINE = booleanPreferencesKey("tts_use_microsoft_online")
        val TTS_ONLINE_BACKEND = stringPreferencesKey("tts_online_backend")
        val MS_NARRATION_VOICE = stringPreferencesKey("ms_narration_voice_short_name")
        val MS_DIALOGUE_VOICE = stringPreferencesKey("ms_dialogue_voice_short_name")
        val TTS_DIALOGUE_VOICE_ENABLED = booleanPreferencesKey("tts_dialogue_voice_enabled")
        val ANDROID_DIALOGUE_VOICE = stringPreferencesKey("android_dialogue_voice_name")
        val TTS_NEURAL_OFFLINE_ENABLED = booleanPreferencesKey("tts_neural_offline_enabled")
        val TTS_NEURAL_VOICE_ID = stringPreferencesKey("tts_neural_voice_id")
        val TTS_NEURAL_DIALOGUE_VOICE_ID = stringPreferencesKey("tts_neural_dialogue_voice_id")
        val UI_FONT_OPTION = stringPreferencesKey("ui_font_option")
        val UI_FONT_SCALE = floatPreferencesKey("ui_font_scale")
        val UI_ICON_SCALE = floatPreferencesKey("ui_icon_scale")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_VOICE_QUALITY = stringPreferencesKey("tts_voice_quality")
        val TTS_EXPRESSIVENESS = stringPreferencesKey("tts_expressiveness")
        val TTS_SENTENCE_PAUSE_MS = intPreferencesKey("tts_sentence_pause_ms")
        val TTS_PRELOAD_CHAPTERS = booleanPreferencesKey("tts_preload_chapters")
        val TTS_PREFETCH_THREADS = intPreferencesKey("tts_prefetch_threads")
        val TTS_READ_FIGURES_TABLES = booleanPreferencesKey("tts_read_figures_tables")
        val TTS_FOCUS_LOCK_AUTO_ENABLED = booleanPreferencesKey("tts_focus_lock_auto_enabled")
        val TTS_FOCUS_LOCK_TIMEOUT_SEC = intPreferencesKey("tts_focus_lock_timeout_sec")
        val TTS_FOCUS_LOCK_DIM_SCREEN = booleanPreferencesKey("tts_focus_lock_dim_screen")
        val OFFLINE_AUDIO_RETENTION_DAYS = intPreferencesKey("offline_audio_retention_days")
        val PREFER_LIVE_VOICE_ON_MISMATCH = booleanPreferencesKey("prefer_live_voice_on_mismatch")
        val TRANSLATION_LANG = stringPreferencesKey("translation_lang")
        val TRANSLATION_DISPLAY_MODE = stringPreferencesKey("translation_display_mode")
        val PRONUNCIATION_RULES = stringPreferencesKey("pronunciation_rules_json")
        val TTS_NOTIFICATION_ENABLED = booleanPreferencesKey("tts_notification_enabled")
        val AUTO_CHECK_FICS_ON_STARTUP = booleanPreferencesKey("auto_check_fics_on_startup")
        val AUTO_ORGANIZE_ON_IMPORT = booleanPreferencesKey("auto_organize_on_import")
        val PDF_NATURAL_SCROLL_VERTICAL = booleanPreferencesKey("pdf_natural_scroll_vertical")
        val OCR_LANGUAGE = stringPreferencesKey("ocr_language")
        val PREFERRED_TRANSLATOR_ENGINE = stringPreferencesKey("preferred_translator_engine")
        val PREFERRED_WORD_TRANSLATOR_ENGINE = stringPreferencesKey("preferred_word_translator_engine")
        val PREFERRED_DICTIONARY_SOURCE = stringPreferencesKey("preferred_dictionary_source")
        val BILINGUAL_AUTO_VOICE = booleanPreferencesKey("bilingual_auto_voice")
        val TRANSLATED_MS_VOICE = stringPreferencesKey("translated_ms_voice_short_name")
        val TRANSLATED_ANDROID_VOICE = stringPreferencesKey("translated_android_voice_name")
        val TRANSLATED_NEURAL_VOICE = stringPreferencesKey("translated_neural_voice_id")
        val TRANSLATED_DIALOGUE_VOICE_ENABLED = booleanPreferencesKey("translated_dialogue_voice_enabled")
        val TRANSLATED_MS_DIALOGUE_VOICE = stringPreferencesKey("translated_ms_dialogue_voice_short_name")
        val TRANSLATED_ANDROID_DIALOGUE_VOICE = stringPreferencesKey("translated_android_dialogue_voice_name")
        val TRANSLATED_NEURAL_DIALOGUE_VOICE = stringPreferencesKey("translated_neural_dialogue_voice_id")
        val LANGUAGE_HIDE_TRANSLATION_UNTIL_TAP = booleanPreferencesKey("language_hide_translation_until_tap")
        val LANGUAGE_SHADOWING_PAUSE_MS = intPreferencesKey("language_shadowing_pause_ms")
        val LANGUAGE_ORIGINAL_RATE_MUL = floatPreferencesKey("language_original_rate_mul")
        val LANGUAGE_TRANSLATION_RATE_MUL = floatPreferencesKey("language_translation_rate_mul")
        val LANGUAGE_BILINGUAL_CYCLE_PATTERN = stringPreferencesKey("language_bilingual_cycle_pattern")
        val LANGUAGE_SENTENCE_REPEAT_COUNT = intPreferencesKey("language_sentence_repeat_count")
        val LANGUAGE_HIGHLIGHT_SAVED_WORDS = booleanPreferencesKey("language_highlight_saved_words")
        val SKIPPED_TTS_WORDS_JSON = stringPreferencesKey("skipped_tts_words_json")
        val CLOUD_SYNC_BOOKS_ENABLED = booleanPreferencesKey("cloud_sync_books_enabled")
        val CLOUD_SYNC_PROGRESS_ENABLED = booleanPreferencesKey("cloud_sync_progress_enabled")
        val CLOUD_SYNC_HIGHLIGHTS_ENABLED = booleanPreferencesKey("cloud_sync_highlights_enabled")
        val CLOUD_SYNC_HISTORY_ENABLED = booleanPreferencesKey("cloud_sync_history_enabled")
        val CLOUD_SYNC_SETTINGS_ENABLED = booleanPreferencesKey("cloud_sync_settings_enabled")
        val READING_DAILY_GOAL_MINUTES = intPreferencesKey("reading_daily_goal_minutes")
        val READING_DAILY_GOAL_CHAPTERS = intPreferencesKey("reading_daily_goal_chapters")
        val READING_GOAL_UNIT = stringPreferencesKey("reading_goal_unit")
        val READING_REST_DAYS_MASK = intPreferencesKey("reading_rest_days_mask")
        val READING_REST_DATE_KEYS_JSON = stringPreferencesKey("reading_rest_date_keys_json")
        val ANNUAL_READING_GOAL_BOOKS = intPreferencesKey("annual_reading_goal_books")
        val AI_PROVIDER = stringPreferencesKey("ai_provider_option")
        val AI_API_KEYS_JSON = stringPreferencesKey("ai_api_keys_json")
        val AI_GEMINI_KEYS_JSON = stringPreferencesKey("ai_gemini_keys_json")
        val AI_ACTIVE_GEMINI_KEY_ID = stringPreferencesKey("ai_active_gemini_key_id")
        val AI_MODEL_OVERRIDES_JSON = stringPreferencesKey("ai_model_overrides_json")
        val AI_CUSTOM_BASE_URL = stringPreferencesKey("ai_custom_base_url")
        val LAST_LISTENED_POSITIONS_JSON = stringPreferencesKey("last_listened_positions_json")
        val BOOK_VOICE_PROFILES_JSON = stringPreferencesKey("book_voice_profiles_json")
        val CUSTOM_FOLDERS_JSON = stringPreferencesKey("custom_library_folders_json")
    }

    private val appContext: Context = context.applicationContext
    private val bootPrefs by lazy {
        appContext.getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun readBootPreferences(): ReaderPreferences {
        val theme = ReaderThemeMode.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_THEME_MODE, null)
        } ?: ReaderThemeMode.AURORA_GLOW
        val accent = AccentColorOption.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_ACCENT_COLOR, null)
        } ?: AccentColorOption.THEME_DEFAULT
        val layoutStyle = ReaderLayoutStyle.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_LAYOUT_STYLE, null)
        } ?: ReaderLayoutStyle.GLOW_GLASS
        val tabPos = AppTabPosition.fromPersisted(bootPrefs.getString(BOOT_TAB_POSITION, null))
        val iconPack = AppIconPack.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_ICON_PACK, null)
        } ?: AppIconPack.AUTO_BY_LAYOUT
        val brandIconStyle = AppBrandIconStyle.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_BRAND_ICON_STYLE, null)
        } ?: AppBrandIconStyle.AURA_DUO
        val playerStyle = PlayerVisualStyle.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_PLAYER_STYLE, null)
        } ?: PlayerVisualStyle.AUTO_BY_LAYOUT
        val libraryLayout = LibraryLayoutMode.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_LIBRARY_LAYOUT, null)
        } ?: LibraryLayoutMode.GRID
        val uiFont = UiFontOption.entries.firstOrNull {
            it.name == bootPrefs.getString(BOOT_UI_FONT_OPTION, null)
        } ?: UiFontOption.SYSTEM_DEFAULT
        val uiFontScale = bootPrefs.getFloat(BOOT_UI_FONT_SCALE, 1.0f)
            .safeFiniteCoerced(1.0f, 0.80f, 1.40f)
        val uiIconScale = bootPrefs.getFloat(BOOT_UI_ICON_SCALE, 1.0f)
            .safeFiniteCoerced(1.0f, 0.75f, 1.45f)
        val navCollapsed = bootPrefs.getBoolean(BOOT_NAV_COLLAPSED, false)
        val rememberLoc = bootPrefs.getBoolean(BOOT_REMEMBER_LAST_LOC, false)
        val lastTab = bootPrefs.getString(BOOT_LAST_APP_TAB, "LIBRARY") ?: "LIBRARY"
        val lastBook = bootPrefs.getString(BOOT_LAST_BOOK_ID, null)?.takeIf { it.isNotBlank() }
        return ReaderPreferences(
            themeMode = theme,
            accentColor = accent,
            readerLayoutStyle = layoutStyle,
            appTabPosition = tabPos,
            appIconPack = iconPack,
            appBrandIconStyle = brandIconStyle,
            playerVisualStyle = playerStyle,
            libraryLayoutMode = libraryLayout,
            uiFontOption = uiFont,
            uiFontScale = uiFontScale,
            uiIconScale = uiIconScale,
            appNavBarCollapsed = navCollapsed,
            rememberLastLocation = rememberLoc,
            lastAppTab = lastTab,
            lastBookId = lastBook
        )
    }

    fun readLastBookCoverHex(): String? =
        bootPrefs.getString(BOOT_LAST_COVER_HEX, null)?.takeIf { it.isNotBlank() }

    fun saveLastBookCoverHex(hex: String?) {
        val clean = hex?.trim()?.takeIf { it.isNotBlank() }
        if (readLastBookCoverHex() == clean) return
        bootPrefs.edit().apply {
            if (clean == null) remove(BOOT_LAST_COVER_HEX)
            else putString(BOOT_LAST_COVER_HEX, clean)
        }.apply()
    }

    fun saveLastAppLocationFast(tabName: String, bookId: String?) {
        val cleanTab = tabName.trim().ifBlank { "LIBRARY" }
        val cleanBook = bookId?.trim()?.takeIf { it.isNotBlank() }
        bootPrefs.edit().apply {
            putString(BOOT_LAST_APP_TAB, cleanTab)
            if (cleanBook == null) remove(BOOT_LAST_BOOK_ID)
            else putString(BOOT_LAST_BOOK_ID, cleanBook)
        }.apply()
    }

    private fun syncBootSnapshot(prefs: ReaderPreferences) {
        bootPrefs.edit()
            .putString(BOOT_THEME_MODE, prefs.themeMode.name)
            .putString(BOOT_ACCENT_COLOR, prefs.accentColor.name)
            .putString(BOOT_LAYOUT_STYLE, prefs.readerLayoutStyle.name)
            .putString(BOOT_TAB_POSITION, prefs.appTabPosition.name)
            .putString(BOOT_ICON_PACK, prefs.appIconPack.name)
            .putString(BOOT_BRAND_ICON_STYLE, prefs.appBrandIconStyle.name)
            .putString(BOOT_PLAYER_STYLE, prefs.playerVisualStyle.name)
            .putString(BOOT_LIBRARY_LAYOUT, prefs.libraryLayoutMode.name)
            .putString(BOOT_UI_FONT_OPTION, prefs.uiFontOption.name)
            .putFloat(BOOT_UI_FONT_SCALE, prefs.uiFontScale)
            .putFloat(BOOT_UI_ICON_SCALE, prefs.uiIconScale)
            .putBoolean(BOOT_NAV_COLLAPSED, prefs.appNavBarCollapsed)
            .putBoolean(BOOT_REMEMBER_LAST_LOC, prefs.rememberLastLocation)
            .putString(BOOT_LAST_APP_TAB, prefs.lastAppTab)
            .apply {
                if (prefs.lastBookId.isNullOrBlank()) remove(BOOT_LAST_BOOK_ID)
                else putString(BOOT_LAST_BOOK_ID, prefs.lastBookId)
            }
            .apply()
    }

    val preferences: Flow<ReaderPreferences> = appContext.readerDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences())
            else throw exception
        }
        .map { prefs ->
        val theme = ReaderThemeMode.entries.firstOrNull {
            it.name == prefs[Keys.THEME_MODE]
        } ?: ReaderThemeMode.AURORA_GLOW
        val accent = AccentColorOption.entries.firstOrNull {
            it.name == prefs[Keys.ACCENT_COLOR]
        } ?: AccentColorOption.THEME_DEFAULT
        val font = ReaderFontOption.entries.firstOrNull {
            it.name == prefs[Keys.FONT_OPTION]
        } ?: ReaderFontOption.LITERATA
        val align = ReaderTextAlign.entries.firstOrNull {
            it.name == prefs[Keys.TEXT_ALIGN]
        } ?: ReaderTextAlign.JUSTIFY
        val narrationMode = AudioNarrationMode.entries.firstOrNull {
            it.name == prefs[Keys.NARRATION_MODE]
        } ?: AudioNarrationMode.ORIGINAL
        val translationDisplayMode = TranslationDisplayMode.entries.firstOrNull {
            it.name == prefs[Keys.TRANSLATION_DISPLAY_MODE]
        } ?: if (narrationMode == AudioNarrationMode.BOTH) {
            TranslationDisplayMode.BILINGUAL
        } else {
            TranslationDisplayMode.ORIGINAL
        }
        val readingMode = ReaderReadingMode.entries.firstOrNull {
            it.name == prefs[Keys.READING_MODE]
        } ?: ReaderReadingMode.BY_CHAPTER
        val readerLayoutStyle = ReaderLayoutStyle.entries.firstOrNull {
            it.name == prefs[Keys.READER_LAYOUT_STYLE]
        } ?: ReaderLayoutStyle.GLOW_GLASS
        val appTabPosition = AppTabPosition.fromPersisted(prefs[Keys.APP_TAB_POSITION])
        val appIconPack = AppIconPack.entries.firstOrNull {
            it.name == prefs[Keys.APP_ICON_PACK]
        } ?: AppIconPack.AUTO_BY_LAYOUT
        val appBrandIconStyle = AppBrandIconStyle.entries.firstOrNull {
            it.name == prefs[Keys.APP_BRAND_ICON_STYLE]
        } ?: AppBrandIconStyle.AURA_DUO
        val playerVisualStyle = PlayerVisualStyle.entries.firstOrNull {
            it.name == prefs[Keys.PLAYER_VISUAL_STYLE]
        } ?: PlayerVisualStyle.AUTO_BY_LAYOUT
        val libraryLayoutMode = LibraryLayoutMode.entries.firstOrNull {
            it.name == prefs[Keys.LIBRARY_LAYOUT_MODE]
        } ?: LibraryLayoutMode.GRID

        val legacyUnderlineIds = prefs[Keys.UNDERLINE_IDS] ?: emptySet()
        val parsedStyles = parseMarkStylesJson(prefs[Keys.HIGHLIGHT_MARK_STYLES]).toMutableMap()
        legacyUnderlineIds.forEach { legacyId ->
            parsedStyles.putIfAbsent(legacyId, HighlightMarkStyle.UNDERLINE)
        }
        val defaultStyle = HighlightMarkStyle.entries.firstOrNull {
            it.key == prefs[Keys.DEFAULT_HIGHLIGHT_STYLE]
        } ?: HighlightMarkStyle.FILL
        val customColors = parseCustomColorsJson(prefs[Keys.CUSTOM_HIGHLIGHT_COLORS])

        val aiProvider = AiProviderOption.entries.firstOrNull {
            it.name == prefs[Keys.AI_PROVIDER]
        } ?: AiProviderOption.NONE
        val apiKeysMap = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON])
        val legacyGeminiKey = apiKeysMap[AiProviderOption.GEMINI_API.name]?.trim().orEmpty()
        val parsedGeminiKeys = parseGeminiKeysJson(prefs[Keys.AI_GEMINI_KEYS_JSON]).ifEmpty {
            if (legacyGeminiKey.isNotEmpty()) {
                listOf(
                    GeminiApiKeyEntry(
                        id = "legacy_gemini",
                        label = "Chave Principal",
                        key = legacyGeminiKey
                    )
                )
            } else {
                emptyList()
            }
        }
        val storedActiveGeminiId = prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID].orEmpty()
        val resolvedActiveGeminiId = parsedGeminiKeys
            .firstOrNull { it.id == storedActiveGeminiId }?.id
            ?: parsedGeminiKeys.firstOrNull()?.id
            ?: ""
        val aiSettings = UserAiSettings(
            provider = aiProvider,
            apiKeys = apiKeysMap,
            modelOverrides = normalizeLegacyGeminiModelOverrides(parseStringMapJson(prefs[Keys.AI_MODEL_OVERRIDES_JSON])),
            customBaseUrl = prefs[Keys.AI_CUSTOM_BASE_URL].orEmpty(),
            geminiApiKeys = parsedGeminiKeys,
            activeGeminiKeyId = resolvedActiveGeminiId
        )

        val uiFontOption = UiFontOption.entries.firstOrNull {
            it.name == prefs[Keys.UI_FONT_OPTION]
        } ?: UiFontOption.SYSTEM_DEFAULT

        val audiobookPlayerLayout = AudiobookPlayerLayout.entries.firstOrNull {
            it.name == prefs[Keys.AUDIOBOOK_PLAYER_LAYOUT]
        } ?: AudiobookPlayerLayout.VINYL_STUDIO
        val parsedSectionOrder = prefs[Keys.HOME_SECTION_ORDER]
            ?.split(',')
            ?.mapNotNull { token -> HomeSectionType.entries.firstOrNull { it.name == token.trim() } }
            ?.distinct()
            .orEmpty()
        val homeSectionOrder = (parsedSectionOrder + HomeSectionType.entries).distinct()

        ReaderPreferences(
            themeMode = theme,
            accentColor = accent,
            fontOption = font,
            fontSizeSp = prefs[Keys.FONT_SIZE].safeFiniteCoerced(18f, 13f, 30f),
            lineHeightMultiplier = prefs[Keys.LINE_HEIGHT].safeFiniteCoerced(1.55f, 1.2f, 2.2f),
            letterSpacingSp = prefs[Keys.LETTER_SPACING].safeFiniteCoerced(0f, -0.5f, 2.5f),
            paragraphSpacingDp = prefs[Keys.PARAGRAPH_SPACING].safeFiniteCoerced(14f, 2f, 48f),
            horizontalPaddingDp = prefs[Keys.HORIZONTAL_PADDING].safeFiniteCoerced(22f, 12f, 44f),
            textAlign = align,
            isBoldText = prefs[Keys.BOLD_TEXT] ?: false,
            hyphenationEnabled = prefs[Keys.HYPHENATION_ENABLED] ?: false,
            autoScrollSpeed = prefs[Keys.AUTOSCROLL_SPEED].safeFiniteCoerced(1.0f, 0.4f, 3.0f),
            audioNarrationMode = narrationMode,
            translationDisplayMode = translationDisplayMode,
            readingMode = readingMode,
            readerLayoutStyle = readerLayoutStyle,
            appTabPosition = appTabPosition,
            appIconPack = appIconPack,
            appBrandIconStyle = appBrandIconStyle,
            playerVisualStyle = playerVisualStyle,
            libraryLayoutMode = libraryLayoutMode,
            libraryGridColumns = (prefs[Keys.LIBRARY_GRID_COLUMNS] ?: 0).coerceIn(0, 5),
            homeTitle = prefs[Keys.HOME_TITLE]?.takeIf { it.isNotBlank() } ?: "GlowReader",
            showHeroOnHome = prefs[Keys.SHOW_HERO_ON_HOME] ?: true,
            showHomeStatsBar = prefs[Keys.SHOW_HOME_STATS_BAR] ?: true,
            showHomeSearchBar = prefs[Keys.SHOW_HOME_SEARCH_BAR] ?: true,
            showHomeFilterChips = prefs[Keys.SHOW_HOME_FILTER_CHIPS] ?: true,
            homeSectionOrder = homeSectionOrder,
            customFolders = parseStringListJson(prefs[Keys.CUSTOM_FOLDERS_JSON]),
            showProgressOnCovers = prefs[Keys.SHOW_PROGRESS_ON_COVERS] ?: true,
            audiobookPlayerMode = prefs[Keys.AUDIOBOOK_PLAYER_MODE] ?: false,
            audiobookPlayerShowText = prefs[Keys.AUDIOBOOK_PLAYER_SHOW_TEXT] ?: true,
            audiobookPlayerLayout = audiobookPlayerLayout,
            showMiniPlayerOutsideReader = prefs[Keys.SHOW_MINI_PLAYER_OUTSIDE_READER] ?: true,
            tapWordQuickMenuEnabled = prefs[Keys.TAP_WORD_QUICK_MENU] ?: false,
            autoHideTabsOnRead = prefs[Keys.AUTO_HIDE_TABS_ON_READ] ?: false,
            appNavBarCollapsed = prefs[Keys.APP_NAV_BAR_COLLAPSED] ?: false,
            rememberLastLocation = prefs[Keys.REMEMBER_LAST_LOCATION] ?: false,
            lastAppTab = prefs[Keys.LAST_APP_TAB]?.takeIf { it.isNotBlank() } ?: "LIBRARY",
            lastBookId = prefs[Keys.LAST_BOOK_ID]?.takeIf { it.isNotBlank() },
            keepScreenOnWhileReading = prefs[Keys.KEEP_SCREEN_ON_WHILE_READING] ?: false,
            showPageFrame = prefs[Keys.SHOW_PAGE_FRAME] ?: false,
            underlineHighlightIds = legacyUnderlineIds,
            highlightMarkStyles = parsedStyles,
            defaultHighlightStyle = defaultStyle,
            highlightOpacity = prefs[Keys.HIGHLIGHT_OPACITY].safeFiniteCoerced(0.78f, 0.25f, 1.0f),
            customHighlightColors = customColors,
            ttsEnginePackage = prefs[Keys.TTS_ENGINE]?.takeIf { it.isNotBlank() },
            ttsVoiceName = prefs[Keys.TTS_VOICE]?.takeIf { it.isNotBlank() },
            ttsUseMicrosoftOnline = prefs[Keys.TTS_USE_MICROSOFT_ONLINE] ?: false,
            ttsOnlineBackend = (prefs[Keys.TTS_ONLINE_BACKEND]?.uppercase()?.takeIf { it == "MICROSOFT" || it == "RUST" }) ?: "RUST",
            msNarrationVoiceShortName = prefs[Keys.MS_NARRATION_VOICE]?.takeIf { it.isNotBlank() }
                ?: "pt-BR-FranciscaNeural",
            msDialogueVoiceShortName = prefs[Keys.MS_DIALOGUE_VOICE]?.takeIf { it.isNotBlank() }
                ?: "pt-BR-AntonioNeural",
            ttsDialogueVoiceEnabled = prefs[Keys.TTS_DIALOGUE_VOICE_ENABLED] ?: false,
            androidDialogueVoiceName = prefs[Keys.ANDROID_DIALOGUE_VOICE]?.takeIf { it.isNotBlank() },
            ttsNeuralOfflineEnabled = prefs[Keys.TTS_NEURAL_OFFLINE_ENABLED] ?: false,
            ttsNeuralVoiceId = prefs[Keys.TTS_NEURAL_VOICE_ID]
                ?.takeIf { it.isNotBlank() && !it.startsWith("pocket:") && !it.startsWith("clone:") }
                ?: "paradee:pf_dora",
            ttsNeuralDialogueVoiceId = prefs[Keys.TTS_NEURAL_DIALOGUE_VOICE_ID]
                ?.takeIf { it.isNotBlank() && !it.startsWith("pocket:") && !it.startsWith("clone:") },
            uiFontOption = uiFontOption,
            uiFontScale = prefs[Keys.UI_FONT_SCALE].safeFiniteCoerced(1.0f, 0.80f, 1.40f),
            uiIconScale = prefs[Keys.UI_ICON_SCALE].safeFiniteCoerced(1.0f, 0.75f, 1.45f),
            ttsSpeechRate = prefs[Keys.TTS_RATE].safeFiniteCoerced(1.0f, 0.5f, 2.5f),
            ttsPitch = prefs[Keys.TTS_PITCH].safeFiniteCoerced(1.0f, 0.6f, 1.6f),
            ttsVoiceQuality = TtsVoiceQuality.entries.firstOrNull {
                it.name == prefs[Keys.TTS_VOICE_QUALITY]
            } ?: TtsVoiceQuality.BALANCED,
            ttsExpressiveness = TtsExpressiveness.entries.firstOrNull {
                it.name == prefs[Keys.TTS_EXPRESSIVENESS]
            } ?: TtsExpressiveness.DEFAULT,
            ttsSentencePauseMs = (prefs[Keys.TTS_SENTENCE_PAUSE_MS] ?: 160).coerceIn(50, 800),
            ttsPreloadChapters = prefs[Keys.TTS_PRELOAD_CHAPTERS] ?: true,
            ttsPrefetchThreads = (prefs[Keys.TTS_PREFETCH_THREADS] ?: 0).coerceIn(0, 4),
            ttsReadFiguresAndTables = prefs[Keys.TTS_READ_FIGURES_TABLES] ?: true,
            ttsFocusLockAutoEnabled = prefs[Keys.TTS_FOCUS_LOCK_AUTO_ENABLED] ?: false,
            ttsFocusLockTimeoutSec = (prefs[Keys.TTS_FOCUS_LOCK_TIMEOUT_SEC] ?: 15).coerceIn(5, 120),
            ttsFocusLockDimScreen = prefs[Keys.TTS_FOCUS_LOCK_DIM_SCREEN] ?: true,
            offlineAudioRetentionDays = (prefs[Keys.OFFLINE_AUDIO_RETENTION_DAYS] ?: 0).coerceIn(0, 365),
            preferLiveVoiceOnMismatch = prefs[Keys.PREFER_LIVE_VOICE_ON_MISMATCH] ?: true,
            translationTargetLang = prefs[Keys.TRANSLATION_LANG] ?: "Português",
            pronunciationRules = parsePronunciationRulesJson(prefs[Keys.PRONUNCIATION_RULES]),
            ttsNotificationEnabled = prefs[Keys.TTS_NOTIFICATION_ENABLED] ?: true,
            autoCheckFicsOnStartup = prefs[Keys.AUTO_CHECK_FICS_ON_STARTUP] ?: true,
            autoOrganizeOnImport = prefs[Keys.AUTO_ORGANIZE_ON_IMPORT] ?: false,
            pdfNaturalScrollVertical = prefs[Keys.PDF_NATURAL_SCROLL_VERTICAL] ?: true,
            ocrLanguage = prefs[Keys.OCR_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "Português",
            preferredTranslatorEngine = prefs[Keys.PREFERRED_TRANSLATOR_ENGINE]?.takeIf { it.isNotBlank() } ?: "AUTO",
            preferredWordTranslatorEngine = prefs[Keys.PREFERRED_WORD_TRANSLATOR_ENGINE]?.takeIf { it.isNotBlank() } ?: "AUTO",
            preferredDictionarySource = prefs[Keys.PREFERRED_DICTIONARY_SOURCE]?.takeIf { it.isNotBlank() } ?: "AUTO",
            bilingualAutoVoice = prefs[Keys.BILINGUAL_AUTO_VOICE] ?: true,
            translatedMsVoiceShortName = prefs[Keys.TRANSLATED_MS_VOICE].orEmpty(),
            translatedAndroidVoiceName = prefs[Keys.TRANSLATED_ANDROID_VOICE].orEmpty(),
            translatedNeuralVoiceId = prefs[Keys.TRANSLATED_NEURAL_VOICE].orEmpty(),
            translatedDialogueVoiceEnabled = prefs[Keys.TRANSLATED_DIALOGUE_VOICE_ENABLED]
                ?: (prefs[Keys.TTS_DIALOGUE_VOICE_ENABLED] ?: false),
            translatedMsDialogueVoiceShortName = prefs[Keys.TRANSLATED_MS_DIALOGUE_VOICE].orEmpty(),
            translatedAndroidDialogueVoiceName = prefs[Keys.TRANSLATED_ANDROID_DIALOGUE_VOICE].orEmpty(),
            translatedNeuralDialogueVoiceId = prefs[Keys.TRANSLATED_NEURAL_DIALOGUE_VOICE].orEmpty(),
            languageHideTranslationUntilTap = prefs[Keys.LANGUAGE_HIDE_TRANSLATION_UNTIL_TAP] ?: false,
            languageShadowingPauseMs = (prefs[Keys.LANGUAGE_SHADOWING_PAUSE_MS] ?: 0).coerceIn(0, 8000),
            languageOriginalSpeechRateMul = (prefs[Keys.LANGUAGE_ORIGINAL_RATE_MUL] ?: 1.0f).safeFiniteCoerced(1.0f, 0.6f, 1.4f),
            languageTranslationSpeechRateMul = (prefs[Keys.LANGUAGE_TRANSLATION_RATE_MUL] ?: 1.0f).safeFiniteCoerced(1.0f, 0.7f, 1.6f),
            languageBilingualCyclePattern = prefs[Keys.LANGUAGE_BILINGUAL_CYCLE_PATTERN]?.takeIf { it.isNotBlank() } ?: "ORIG_TRANS",
            languageSentenceRepeatCount = (prefs[Keys.LANGUAGE_SENTENCE_REPEAT_COUNT] ?: 1).coerceIn(1, 5),
            languageHighlightSavedWords = prefs[Keys.LANGUAGE_HIGHLIGHT_SAVED_WORDS] ?: true,
            skippedTtsWords = parseStringListJson(prefs[Keys.SKIPPED_TTS_WORDS_JSON]),
            cloudSyncBooksEnabled = prefs[Keys.CLOUD_SYNC_BOOKS_ENABLED] ?: true,
            cloudSyncProgressEnabled = prefs[Keys.CLOUD_SYNC_PROGRESS_ENABLED] ?: true,
            cloudSyncHighlightsEnabled = prefs[Keys.CLOUD_SYNC_HIGHLIGHTS_ENABLED] ?: true,
            cloudSyncHistoryEnabled = prefs[Keys.CLOUD_SYNC_HISTORY_ENABLED] ?: true,
            cloudSyncSettingsEnabled = prefs[Keys.CLOUD_SYNC_SETTINGS_ENABLED] ?: true,
            readingDailyGoalMinutes = (prefs[Keys.READING_DAILY_GOAL_MINUTES] ?: 20).coerceIn(5, 360),
            readingDailyGoalChapters = (prefs[Keys.READING_DAILY_GOAL_CHAPTERS] ?: 1).coerceIn(1, 30),
            readingGoalUnit = prefs[Keys.READING_GOAL_UNIT]?.takeIf { it == "CHAPTERS" } ?: "MINUTES",
            readingRestDaysMask = (prefs[Keys.READING_REST_DAYS_MASK] ?: 0) and 0b1111111,
            readingRestDateKeys = parseStringListJson(prefs[Keys.READING_REST_DATE_KEYS_JSON]).toSet(),
            annualReadingGoalBooks = (prefs[Keys.ANNUAL_READING_GOAL_BOOKS] ?: 12).coerceIn(1, 365),
            aiSettings = aiSettings,
            lastListenedPositions = parseListenedPositionsJson(prefs[Keys.LAST_LISTENED_POSITIONS_JSON]),
            bookVoiceProfiles = parseBookVoiceProfilesJson(prefs[Keys.BOOK_VOICE_PROFILES_JSON])
        ).also { resolved ->
            runCatching { syncBootSnapshot(resolved) }
        }
    }

    suspend fun setThemeMode(mode: ReaderThemeMode) {
        bootPrefs.edit().putString(BOOT_THEME_MODE, mode.name).apply()
        context.readerDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentColor(option: AccentColorOption) {
        bootPrefs.edit().putString(BOOT_ACCENT_COLOR, option.name).apply()
        context.readerDataStore.edit { it[Keys.ACCENT_COLOR] = option.name }
    }

    suspend fun setFontOption(option: ReaderFontOption) {
        context.readerDataStore.edit { it[Keys.FONT_OPTION] = option.name }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.readerDataStore.edit { it[Keys.FONT_SIZE] = sizeSp.safeFiniteCoerced(18f, 13f, 30f) }
    }

    suspend fun setLineHeight(multiplier: Float) {
        context.readerDataStore.edit { it[Keys.LINE_HEIGHT] = multiplier.safeFiniteCoerced(1.55f, 1.2f, 2.2f) }
    }

    suspend fun setLetterSpacing(spacingSp: Float) {
        context.readerDataStore.edit { it[Keys.LETTER_SPACING] = spacingSp.safeFiniteCoerced(0f, -0.5f, 2.5f) }
    }

    suspend fun setParagraphSpacing(spacingDp: Float) {
        context.readerDataStore.edit { it[Keys.PARAGRAPH_SPACING] = spacingDp.safeFiniteCoerced(14f, 2f, 48f) }
    }

    suspend fun setHorizontalPadding(paddingDp: Float) {
        context.readerDataStore.edit { it[Keys.HORIZONTAL_PADDING] = paddingDp.safeFiniteCoerced(22f, 12f, 44f) }
    }

    suspend fun setTextAlign(align: ReaderTextAlign) {
        context.readerDataStore.edit { it[Keys.TEXT_ALIGN] = align.name }
    }

    suspend fun setBoldText(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.BOLD_TEXT] = enabled }
    }

    suspend fun setHyphenationEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.HYPHENATION_ENABLED] = enabled }
    }

    suspend fun setAutoScrollSpeed(speed: Float) {
        context.readerDataStore.edit { it[Keys.AUTOSCROLL_SPEED] = speed.safeFiniteCoerced(1.0f, 0.4f, 3.0f) }
    }

    suspend fun setAudioNarrationMode(mode: AudioNarrationMode) {
        context.readerDataStore.edit { it[Keys.NARRATION_MODE] = mode.name }
    }

    suspend fun setTranslationDisplayMode(mode: TranslationDisplayMode) {
        context.readerDataStore.edit { it[Keys.TRANSLATION_DISPLAY_MODE] = mode.name }
    }

    suspend fun setTranslationAndNarrationModes(
        displayMode: TranslationDisplayMode,
        narrationMode: AudioNarrationMode
    ) {
        context.readerDataStore.edit {
            it[Keys.TRANSLATION_DISPLAY_MODE] = displayMode.name
            it[Keys.NARRATION_MODE] = narrationMode.name
        }
    }

    suspend fun setReadingMode(mode: ReaderReadingMode) {
        context.readerDataStore.edit { it[Keys.READING_MODE] = mode.name }
    }

    suspend fun setReaderLayoutStyle(style: ReaderLayoutStyle) {
        bootPrefs.edit()
            .putString(BOOT_LAYOUT_STYLE, style.name)
            .putString(BOOT_TAB_POSITION, AppTabPosition.AUTO_BY_LAYOUT.name)
            .putString(BOOT_ICON_PACK, AppIconPack.AUTO_BY_LAYOUT.name)
            .putString(BOOT_PLAYER_STYLE, PlayerVisualStyle.AUTO_BY_LAYOUT.name)
            .apply()
        context.readerDataStore.edit {
            it[Keys.READER_LAYOUT_STYLE] = style.name
            it[Keys.APP_TAB_POSITION] = AppTabPosition.AUTO_BY_LAYOUT.name
            it[Keys.APP_ICON_PACK] = AppIconPack.AUTO_BY_LAYOUT.name
            it[Keys.PLAYER_VISUAL_STYLE] = PlayerVisualStyle.AUTO_BY_LAYOUT.name
        }
    }

    suspend fun setAppTabPosition(position: AppTabPosition) {
        bootPrefs.edit().putString(BOOT_TAB_POSITION, position.name).apply()
        context.readerDataStore.edit { it[Keys.APP_TAB_POSITION] = position.name }
    }

    suspend fun setAppIconPack(pack: AppIconPack) {
        bootPrefs.edit().putString(BOOT_ICON_PACK, pack.name).apply()
        context.readerDataStore.edit { it[Keys.APP_ICON_PACK] = pack.name }
    }

    suspend fun setAppBrandIconStyle(style: AppBrandIconStyle) {
        bootPrefs.edit().putString(BOOT_BRAND_ICON_STYLE, style.name).apply()
        context.readerDataStore.edit { it[Keys.APP_BRAND_ICON_STYLE] = style.name }
    }

    suspend fun setPlayerVisualStyle(style: PlayerVisualStyle) {
        bootPrefs.edit().putString(BOOT_PLAYER_STYLE, style.name).apply()
        context.readerDataStore.edit { it[Keys.PLAYER_VISUAL_STYLE] = style.name }
    }

    suspend fun setLibraryLayoutMode(mode: LibraryLayoutMode) {
        bootPrefs.edit().putString(BOOT_LIBRARY_LAYOUT, mode.name).apply()
        context.readerDataStore.edit { it[Keys.LIBRARY_LAYOUT_MODE] = mode.name }
    }

    suspend fun setLibraryGridColumns(columns: Int) {
        context.readerDataStore.edit { it[Keys.LIBRARY_GRID_COLUMNS] = columns.coerceIn(0, 5) }
    }

    suspend fun setHomeTitle(title: String) {
        context.readerDataStore.edit { it[Keys.HOME_TITLE] = title.trim().ifBlank { "GlowReader" }.take(32) }
    }

    suspend fun setShowHeroOnHome(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_HERO_ON_HOME] = show }
    }

    suspend fun setShowHomeStatsBar(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_HOME_STATS_BAR] = show }
    }

    suspend fun setShowHomeSearchBar(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_HOME_SEARCH_BAR] = show }
    }

    suspend fun setShowHomeFilterChips(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_HOME_FILTER_CHIPS] = show }
    }

    suspend fun setHomeSectionOrder(order: List<HomeSectionType>) {
        val full = (order + HomeSectionType.entries).distinct()
        context.readerDataStore.edit { it[Keys.HOME_SECTION_ORDER] = full.joinToString(",") { s -> s.name } }
    }

    suspend fun addCustomFolder(folderName: String) {
        val clean = folderName.trim().take(32)
        if (clean.isBlank() || clean.equals("Todos", ignoreCase = true)) return
        context.readerDataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.CUSTOM_FOLDERS_JSON]).toMutableList()
            if (current.none { it.equals(clean, ignoreCase = true) }) {
                current.add(clean)
                prefs[Keys.CUSTOM_FOLDERS_JSON] = encodeStringListJson(current)
            }
        }
    }

    suspend fun removeCustomFolder(folderName: String) {
        val clean = folderName.trim()
        context.readerDataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.CUSTOM_FOLDERS_JSON])
                .filterNot { it.equals(clean, ignoreCase = true) }
            prefs[Keys.CUSTOM_FOLDERS_JSON] = encodeStringListJson(current)
        }
    }

    suspend fun resetHomeCustomization() {
        context.readerDataStore.edit {
            it[Keys.LIBRARY_LAYOUT_MODE] = LibraryLayoutMode.GRID.name
            it[Keys.LIBRARY_GRID_COLUMNS] = 0
            it[Keys.HOME_TITLE] = "GlowReader"
            it[Keys.SHOW_HERO_ON_HOME] = true
            it[Keys.SHOW_HOME_STATS_BAR] = true
            it[Keys.SHOW_HOME_SEARCH_BAR] = true
            it[Keys.SHOW_HOME_FILTER_CHIPS] = true
            it[Keys.SHOW_PROGRESS_ON_COVERS] = true
            it[Keys.HOME_SECTION_ORDER] = HomeSectionType.entries.joinToString(",") { s -> s.name }
        }
    }

    suspend fun setShowProgressOnCovers(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_PROGRESS_ON_COVERS] = show }
    }

    suspend fun setAudiobookPlayerMode(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.AUDIOBOOK_PLAYER_MODE] = enabled }
    }

    suspend fun setAudiobookPlayerShowText(showText: Boolean) {
        context.readerDataStore.edit { it[Keys.AUDIOBOOK_PLAYER_SHOW_TEXT] = showText }
    }

    suspend fun setAudiobookPlayerLayout(layout: AudiobookPlayerLayout) {
        context.readerDataStore.edit { it[Keys.AUDIOBOOK_PLAYER_LAYOUT] = layout.name }
    }

    suspend fun setShowMiniPlayerOutsideReader(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_MINI_PLAYER_OUTSIDE_READER] = show }
    }

    suspend fun setTapWordQuickMenuEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TAP_WORD_QUICK_MENU] = enabled }
    }

    suspend fun setAutoHideTabsOnRead(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.AUTO_HIDE_TABS_ON_READ] = enabled }
    }

    suspend fun setAppNavBarCollapsed(collapsed: Boolean) {
        bootPrefs.edit().putBoolean(BOOT_NAV_COLLAPSED, collapsed).apply()
        appContext.readerDataStore.edit { it[Keys.APP_NAV_BAR_COLLAPSED] = collapsed }
    }

    suspend fun setRememberLastLocation(enabled: Boolean) {
        bootPrefs.edit().putBoolean(BOOT_REMEMBER_LAST_LOC, enabled).apply()
        appContext.readerDataStore.edit { it[Keys.REMEMBER_LAST_LOCATION] = enabled }
    }

    suspend fun saveLastAppLocation(tabName: String, bookId: String?) {
        val cleanTab = tabName.trim().ifBlank { "LIBRARY" }
        val cleanBook = bookId?.trim()?.takeIf { it.isNotBlank() }
        saveLastAppLocationFast(cleanTab, cleanBook)
        appContext.readerDataStore.edit {
            it[Keys.LAST_APP_TAB] = cleanTab
            if (cleanBook == null) it.remove(Keys.LAST_BOOK_ID)
            else it[Keys.LAST_BOOK_ID] = cleanBook
        }
    }

    suspend fun setShowPageFrame(show: Boolean) {
        context.readerDataStore.edit { it[Keys.SHOW_PAGE_FRAME] = show }
    }

    suspend fun setHighlightMarkStyle(highlightId: String, style: HighlightMarkStyle) {
        context.readerDataStore.edit { prefs ->
            val currentMap = parseMarkStylesJson(prefs[Keys.HIGHLIGHT_MARK_STYLES]).toMutableMap()
            currentMap[highlightId] = style
            prefs[Keys.HIGHLIGHT_MARK_STYLES] = encodeMarkStylesJson(currentMap)

            val legacy = prefs[Keys.UNDERLINE_IDS] ?: emptySet()
            prefs[Keys.UNDERLINE_IDS] = if (style == HighlightMarkStyle.UNDERLINE) legacy + highlightId else legacy - highlightId
        }
    }

    suspend fun removeHighlightMarkStyle(highlightId: String) {
        context.readerDataStore.edit { prefs ->
            val currentMap = parseMarkStylesJson(prefs[Keys.HIGHLIGHT_MARK_STYLES]).toMutableMap()
            if (currentMap.remove(highlightId) != null) {
                prefs[Keys.HIGHLIGHT_MARK_STYLES] = encodeMarkStylesJson(currentMap)
            }
            val legacy = prefs[Keys.UNDERLINE_IDS] ?: emptySet()
            if (highlightId in legacy) {
                prefs[Keys.UNDERLINE_IDS] = legacy - highlightId
            }
        }
    }

    suspend fun setDefaultHighlightStyle(style: HighlightMarkStyle) {
        context.readerDataStore.edit { it[Keys.DEFAULT_HIGHLIGHT_STYLE] = style.key }
    }

    suspend fun setHighlightOpacity(opacity: Float) {
        context.readerDataStore.edit { it[Keys.HIGHLIGHT_OPACITY] = opacity.safeFiniteCoerced(0.78f, 0.25f, 1.0f) }
    }

    suspend fun addCustomHighlightColor(customColor: CustomHighlightColor) {
        context.readerDataStore.edit { prefs ->
            val list = parseCustomColorsJson(prefs[Keys.CUSTOM_HIGHLIGHT_COLORS]).toMutableList()
            list.removeAll { it.colorKey.equals(customColor.colorKey, ignoreCase = true) || it.id == customColor.id }
            list.add(0, customColor)
            prefs[Keys.CUSTOM_HIGHLIGHT_COLORS] = encodeCustomColorsJson(list.take(24))
        }
    }

    suspend fun removeCustomHighlightColor(id: String) {
        context.readerDataStore.edit { prefs ->
            val list = parseCustomColorsJson(prefs[Keys.CUSTOM_HIGHLIGHT_COLORS]).filterNot { it.id == id }
            prefs[Keys.CUSTOM_HIGHLIGHT_COLORS] = encodeCustomColorsJson(list)
        }
    }

    suspend fun setTtsEngine(packageName: String?) {
        context.readerDataStore.edit {
            if (packageName.isNullOrBlank()) it.remove(Keys.TTS_ENGINE)
            else it[Keys.TTS_ENGINE] = packageName
        }
    }

    suspend fun setTtsVoice(voiceName: String?) {
        context.readerDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.TTS_VOICE)
            else it[Keys.TTS_VOICE] = voiceName
        }
    }

    suspend fun setTtsUseMicrosoftOnline(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_USE_MICROSOFT_ONLINE] = enabled }
    }

    suspend fun setTtsOnlineBackend(backend: String) {
        val clean = if (backend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        context.readerDataStore.edit { it[Keys.TTS_ONLINE_BACKEND] = clean }
    }

    suspend fun setTtsOnlineMode(enabled: Boolean, backend: String) {
        val clean = if (backend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        context.readerDataStore.edit {
            it[Keys.TTS_USE_MICROSOFT_ONLINE] = enabled
            it[Keys.TTS_ONLINE_BACKEND] = clean
            if (enabled) it[Keys.TTS_NEURAL_OFFLINE_ENABLED] = false
        }
    }

    suspend fun setOfflineAudioRetentionDays(days: Int) {
        val safe = days.coerceIn(0, 365)
        context.readerDataStore.edit { it[Keys.OFFLINE_AUDIO_RETENTION_DAYS] = safe }
    }

    suspend fun setPreferLiveVoiceOnMismatch(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.PREFER_LIVE_VOICE_ON_MISMATCH] = enabled }
    }

    suspend fun setTtsSourceMode(
        useOnline: Boolean,
        onlineBackend: String? = null,
        neuralOfflineEnabled: Boolean
    ) {
        context.readerDataStore.edit { prefs ->
            prefs[Keys.TTS_NEURAL_OFFLINE_ENABLED] = neuralOfflineEnabled
            prefs[Keys.TTS_USE_MICROSOFT_ONLINE] = if (neuralOfflineEnabled) false else useOnline
            if (!onlineBackend.isNullOrBlank()) {
                val clean = if (onlineBackend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
                prefs[Keys.TTS_ONLINE_BACKEND] = clean
            }
        }
    }

    suspend fun switchToSystemEngine(packageName: String) {
        val cleanPkg = packageName.trim()
        context.readerDataStore.edit { prefs ->
            if (cleanPkg.isBlank()) prefs.remove(Keys.TTS_ENGINE) else prefs[Keys.TTS_ENGINE] = cleanPkg
            prefs.remove(Keys.TTS_VOICE)
            prefs.remove(Keys.ANDROID_DIALOGUE_VOICE)
            prefs[Keys.TTS_USE_MICROSOFT_ONLINE] = false
            prefs[Keys.TTS_NEURAL_OFFLINE_ENABLED] = false
        }
    }

    suspend fun setMsNarrationVoice(shortName: String) {
        context.readerDataStore.edit { it[Keys.MS_NARRATION_VOICE] = shortName.trim() }
    }

    suspend fun setMsDialogueVoice(shortName: String) {
        context.readerDataStore.edit { it[Keys.MS_DIALOGUE_VOICE] = shortName.trim() }
    }

    suspend fun setTtsDialogueVoiceEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_DIALOGUE_VOICE_ENABLED] = enabled }
    }

    suspend fun setAndroidDialogueVoice(voiceName: String?) {
        context.readerDataStore.edit {
            if (voiceName.isNullOrBlank()) it.remove(Keys.ANDROID_DIALOGUE_VOICE)
            else it[Keys.ANDROID_DIALOGUE_VOICE] = voiceName
        }
    }

    suspend fun setTtsNeuralOfflineEnabled(enabled: Boolean) {
        context.readerDataStore.edit {
            it[Keys.TTS_NEURAL_OFFLINE_ENABLED] = enabled
            if (enabled) it[Keys.TTS_USE_MICROSOFT_ONLINE] = false
        }
    }

    suspend fun setTtsNeuralVoiceId(voiceId: String) {
        context.readerDataStore.edit {
            it[Keys.TTS_NEURAL_VOICE_ID] = voiceId.trim().ifBlank { "paradee:pf_dora" }
        }
    }

    suspend fun setTtsNeuralDialogueVoiceId(voiceId: String?) {
        context.readerDataStore.edit {
            if (voiceId.isNullOrBlank()) it.remove(Keys.TTS_NEURAL_DIALOGUE_VOICE_ID)
            else it[Keys.TTS_NEURAL_DIALOGUE_VOICE_ID] = voiceId.trim()
        }
    }

    suspend fun setUiFontOption(option: UiFontOption) {
        bootPrefs.edit().putString(BOOT_UI_FONT_OPTION, option.name).apply()
        context.readerDataStore.edit { it[Keys.UI_FONT_OPTION] = option.name }
    }

    suspend fun setUiFontScale(scale: Float) {
        val coerced = scale.safeFiniteCoerced(1.0f, 0.80f, 1.40f)
        bootPrefs.edit().putFloat(BOOT_UI_FONT_SCALE, coerced).apply()
        context.readerDataStore.edit { it[Keys.UI_FONT_SCALE] = coerced }
    }

    suspend fun setUiIconScale(scale: Float) {
        val coerced = scale.safeFiniteCoerced(1.0f, 0.75f, 1.45f)
        bootPrefs.edit().putFloat(BOOT_UI_ICON_SCALE, coerced).apply()
        context.readerDataStore.edit { it[Keys.UI_ICON_SCALE] = coerced }
    }

    suspend fun setTtsRate(rate: Float) {
        context.readerDataStore.edit { it[Keys.TTS_RATE] = rate.safeFiniteCoerced(1.0f, 0.5f, 2.5f) }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.readerDataStore.edit { it[Keys.TTS_PITCH] = pitch.safeFiniteCoerced(1.0f, 0.6f, 1.6f) }
    }

    suspend fun setTtsVoiceQuality(quality: TtsVoiceQuality) {
        context.readerDataStore.edit { it[Keys.TTS_VOICE_QUALITY] = quality.name }
    }

    suspend fun setTtsExpressiveness(expressiveness: TtsExpressiveness) {
        context.readerDataStore.edit { it[Keys.TTS_EXPRESSIVENESS] = expressiveness.name }
    }

    suspend fun setTtsSentencePauseMs(pauseMs: Int) {
        context.readerDataStore.edit { it[Keys.TTS_SENTENCE_PAUSE_MS] = pauseMs.coerceIn(50, 800) }
    }

    suspend fun setTtsPreloadChapters(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_PRELOAD_CHAPTERS] = enabled }
    }

    suspend fun setTtsPrefetchThreads(threads: Int) {
        context.readerDataStore.edit { it[Keys.TTS_PREFETCH_THREADS] = threads.coerceIn(0, 4) }
    }

    suspend fun setTtsFocusLockAutoEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_FOCUS_LOCK_AUTO_ENABLED] = enabled }
    }

    suspend fun setTtsFocusLockTimeoutSec(seconds: Int) {
        context.readerDataStore.edit { it[Keys.TTS_FOCUS_LOCK_TIMEOUT_SEC] = seconds.coerceIn(5, 120) }
    }

    suspend fun setTtsFocusLockDimScreen(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_FOCUS_LOCK_DIM_SCREEN] = enabled }
    }

    suspend fun setKeepScreenOnWhileReading(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.KEEP_SCREEN_ON_WHILE_READING] = enabled }
    }

    suspend fun setTranslationLanguage(language: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATION_LANG] = language }
    }

    suspend fun setTtsNotificationEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_NOTIFICATION_ENABLED] = enabled }
    }

    suspend fun setTtsReadFiguresAndTables(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TTS_READ_FIGURES_TABLES] = enabled }
    }

    suspend fun setAutoCheckFicsOnStartup(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.AUTO_CHECK_FICS_ON_STARTUP] = enabled }
    }

    suspend fun setAutoOrganizeOnImport(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.AUTO_ORGANIZE_ON_IMPORT] = enabled }
    }

    suspend fun setPdfNaturalScrollVertical(vertical: Boolean) {
        context.readerDataStore.edit { it[Keys.PDF_NATURAL_SCROLL_VERTICAL] = vertical }
    }

    suspend fun setOcrLanguage(language: String) {
        context.readerDataStore.edit { it[Keys.OCR_LANGUAGE] = language.trim().ifBlank { "Português" } }
    }

    suspend fun setPreferredTranslatorEngine(engine: String) {
        context.readerDataStore.edit { it[Keys.PREFERRED_TRANSLATOR_ENGINE] = engine.trim().ifBlank { "AUTO" } }
    }

    suspend fun setPreferredWordTranslatorEngine(engine: String) {
        context.readerDataStore.edit { it[Keys.PREFERRED_WORD_TRANSLATOR_ENGINE] = engine.trim().ifBlank { "AUTO" } }
    }

    suspend fun setPreferredDictionarySource(source: String) {
        context.readerDataStore.edit { it[Keys.PREFERRED_DICTIONARY_SOURCE] = source.trim().ifBlank { "AUTO" } }
    }

    suspend fun setBilingualAutoVoice(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.BILINGUAL_AUTO_VOICE] = enabled }
    }

    suspend fun setTranslatedMsVoice(shortName: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_MS_VOICE] = shortName.trim() }
    }

    suspend fun setTranslatedAndroidVoice(voiceName: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_ANDROID_VOICE] = voiceName.trim() }
    }

    suspend fun setTranslatedNeuralVoice(voiceId: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_NEURAL_VOICE] = voiceId.trim() }
    }

    suspend fun setLanguageHideTranslationUntilTap(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.LANGUAGE_HIDE_TRANSLATION_UNTIL_TAP] = enabled }
    }

    suspend fun setLanguageShadowingPauseMs(pauseMs: Int) {
        context.readerDataStore.edit { it[Keys.LANGUAGE_SHADOWING_PAUSE_MS] = pauseMs.coerceIn(0, 8000) }
    }

    suspend fun setLanguageOriginalSpeechRateMul(multiplier: Float) {
        context.readerDataStore.edit {
            it[Keys.LANGUAGE_ORIGINAL_RATE_MUL] = multiplier.safeFiniteCoerced(1.0f, 0.6f, 1.4f)
        }
    }

    suspend fun setLanguageTranslationSpeechRateMul(multiplier: Float) {
        context.readerDataStore.edit {
            it[Keys.LANGUAGE_TRANSLATION_RATE_MUL] = multiplier.safeFiniteCoerced(1.0f, 0.7f, 1.6f)
        }
    }

    suspend fun setLanguageBilingualCyclePattern(patternId: String) {
        context.readerDataStore.edit {
            it[Keys.LANGUAGE_BILINGUAL_CYCLE_PATTERN] = patternId.trim().ifBlank { "ORIG_TRANS" }
        }
    }

    suspend fun setLanguageSentenceRepeatCount(count: Int) {
        context.readerDataStore.edit { it[Keys.LANGUAGE_SENTENCE_REPEAT_COUNT] = count.coerceIn(1, 5) }
    }

    suspend fun setLanguageHighlightSavedWords(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.LANGUAGE_HIGHLIGHT_SAVED_WORDS] = enabled }
    }

    suspend fun setTranslatedDialogueVoiceEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_DIALOGUE_VOICE_ENABLED] = enabled }
    }

    suspend fun setTranslatedMsDialogueVoice(shortName: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_MS_DIALOGUE_VOICE] = shortName.trim() }
    }

    suspend fun setTranslatedAndroidDialogueVoice(voiceName: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_ANDROID_DIALOGUE_VOICE] = voiceName.trim() }
    }

    suspend fun setTranslatedNeuralDialogueVoice(voiceId: String) {
        context.readerDataStore.edit { it[Keys.TRANSLATED_NEURAL_DIALOGUE_VOICE] = voiceId.trim() }
    }

    suspend fun addSkippedTtsWord(rawWord: String) {
        val clean = rawWord.trim()
        if (clean.isEmpty()) return
        context.readerDataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.SKIPPED_TTS_WORDS_JSON]).toMutableList()
            if (current.none { it.equals(clean, ignoreCase = true) }) {
                current.add(clean)
                prefs[Keys.SKIPPED_TTS_WORDS_JSON] = encodeStringListJson(current)
            }
        }
    }

    suspend fun removeSkippedTtsWord(rawWord: String) {
        context.readerDataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.SKIPPED_TTS_WORDS_JSON])
                .filterNot { it.equals(rawWord.trim(), ignoreCase = true) }
            prefs[Keys.SKIPPED_TTS_WORDS_JSON] = encodeStringListJson(current)
        }
    }

    suspend fun clearSkippedTtsWords() {
        context.readerDataStore.edit { prefs ->
            prefs[Keys.SKIPPED_TTS_WORDS_JSON] = "[]"
        }
    }

    suspend fun setCloudSyncBooksEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.CLOUD_SYNC_BOOKS_ENABLED] = enabled }
    }

    suspend fun setCloudSyncProgressEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.CLOUD_SYNC_PROGRESS_ENABLED] = enabled }
    }

    suspend fun setCloudSyncHighlightsEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.CLOUD_SYNC_HIGHLIGHTS_ENABLED] = enabled }
    }

    suspend fun setCloudSyncHistoryEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.CLOUD_SYNC_HISTORY_ENABLED] = enabled }
    }

    suspend fun setCloudSyncSettingsEnabled(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.CLOUD_SYNC_SETTINGS_ENABLED] = enabled }
    }

    fun exportSettingsJson(prefs: ReaderPreferences): String = SettingsBackupCodec.encode(prefs)

    suspend fun importSettingsJson(rawJson: String): Boolean {
        val obj = SettingsBackupCodec.parse(rawJson) ?: return false
        context.readerDataStore.edit { p ->
            SettingsBackupCodec.safeEnumName(obj, "themeMode", SettingsBackupCodec.themeModeNames)?.let { p[Keys.THEME_MODE] = it }
            SettingsBackupCodec.safeEnumName(obj, "accentColor", SettingsBackupCodec.accentColorNames)?.let { p[Keys.ACCENT_COLOR] = it }
            SettingsBackupCodec.safeEnumName(obj, "readerLayoutStyle", SettingsBackupCodec.layoutStyleNames)?.let { p[Keys.READER_LAYOUT_STYLE] = it }
            if (obj.has("appTabPosition")) {
                p[Keys.APP_TAB_POSITION] = AppTabPosition.fromPersisted(obj.optString("appTabPosition")).name
            }
            SettingsBackupCodec.safeEnumName(obj, "appIconPack", SettingsBackupCodec.iconPackNames)?.let { p[Keys.APP_ICON_PACK] = it }
            SettingsBackupCodec.safeEnumName(obj, "appBrandIconStyle", SettingsBackupCodec.brandIconStyleNames)?.let { p[Keys.APP_BRAND_ICON_STYLE] = it }
            SettingsBackupCodec.safeEnumName(obj, "playerVisualStyle", SettingsBackupCodec.playerStyleNames)?.let { p[Keys.PLAYER_VISUAL_STYLE] = it }
            SettingsBackupCodec.safeEnumName(obj, "libraryLayoutMode", SettingsBackupCodec.libraryLayoutNames)?.let { p[Keys.LIBRARY_LAYOUT_MODE] = it }
            if (obj.has("libraryGridColumns")) p[Keys.LIBRARY_GRID_COLUMNS] = obj.optInt("libraryGridColumns", 0).coerceIn(0, 4)
            if (obj.has("homeTitle")) p[Keys.HOME_TITLE] = obj.optString("homeTitle").trim().ifBlank { "GlowReader" }.take(60)
            if (obj.has("showHeroOnHome")) p[Keys.SHOW_HERO_ON_HOME] = obj.optBoolean("showHeroOnHome", true)
            if (obj.has("showHomeStatsBar")) p[Keys.SHOW_HOME_STATS_BAR] = obj.optBoolean("showHomeStatsBar", true)
            if (obj.has("showHomeSearchBar")) p[Keys.SHOW_HOME_SEARCH_BAR] = obj.optBoolean("showHomeSearchBar", true)
            if (obj.has("showHomeFilterChips")) p[Keys.SHOW_HOME_FILTER_CHIPS] = obj.optBoolean("showHomeFilterChips", true)
            SettingsBackupCodec.safeStringList(obj, "homeSectionOrder", 20)?.let { list ->
                val valid = list.filter { it in SettingsBackupCodec.homeSectionNames }.distinct()
                if (valid.isNotEmpty()) p[Keys.HOME_SECTION_ORDER] = valid.joinToString(",")
            }
            SettingsBackupCodec.safeStringList(obj, "customFolders", 60)?.let { list ->
                p[Keys.CUSTOM_FOLDERS_JSON] = JSONArray(list).toString()
            }
            if (obj.has("showProgressOnCovers")) p[Keys.SHOW_PROGRESS_ON_COVERS] = obj.optBoolean("showProgressOnCovers", true)
            SettingsBackupCodec.safeEnumName(obj, "uiFontOption", SettingsBackupCodec.uiFontNames)?.let { p[Keys.UI_FONT_OPTION] = it }
            SettingsBackupCodec.safeFloat(obj, "uiFontScale", 0.75f, 1.45f)?.let { p[Keys.UI_FONT_SCALE] = it }
            SettingsBackupCodec.safeFloat(obj, "uiIconScale", 0.75f, 1.45f)?.let { p[Keys.UI_ICON_SCALE] = it }

            SettingsBackupCodec.safeEnumName(obj, "fontOption", SettingsBackupCodec.readerFontNames)?.let { p[Keys.FONT_OPTION] = it }
            SettingsBackupCodec.safeFloat(obj, "fontSizeSp", 11f, 36f)?.let { p[Keys.FONT_SIZE] = it }
            SettingsBackupCodec.safeFloat(obj, "lineHeightMultiplier", 1.1f, 2.4f)?.let { p[Keys.LINE_HEIGHT] = it }
            SettingsBackupCodec.safeFloat(obj, "letterSpacingSp", -0.5f, 3.0f)?.let { p[Keys.LETTER_SPACING] = it }
            SettingsBackupCodec.safeFloat(obj, "paragraphSpacingDp", 0f, 36f)?.let { p[Keys.PARAGRAPH_SPACING] = it }
            SettingsBackupCodec.safeFloat(obj, "horizontalPaddingDp", 4f, 48f)?.let { p[Keys.HORIZONTAL_PADDING] = it }
            SettingsBackupCodec.safeEnumName(obj, "textAlign", SettingsBackupCodec.textAlignNames)?.let { p[Keys.TEXT_ALIGN] = it }
            if (obj.has("isBoldText")) p[Keys.BOLD_TEXT] = obj.optBoolean("isBoldText", false)
            if (obj.has("hyphenationEnabled")) p[Keys.HYPHENATION_ENABLED] = obj.optBoolean("hyphenationEnabled", false)
            SettingsBackupCodec.safeFloat(obj, "autoScrollSpeed", 0.25f, 4.0f)?.let { p[Keys.AUTOSCROLL_SPEED] = it }
            SettingsBackupCodec.safeEnumName(obj, "readingMode", SettingsBackupCodec.readingModeNames)?.let { p[Keys.READING_MODE] = it }
            if (obj.has("tapWordQuickMenuEnabled")) p[Keys.TAP_WORD_QUICK_MENU] = obj.optBoolean("tapWordQuickMenuEnabled", false)
            if (obj.has("autoHideTabsOnRead")) p[Keys.AUTO_HIDE_TABS_ON_READ] = obj.optBoolean("autoHideTabsOnRead", false)
            if (obj.has("appNavBarCollapsed")) p[Keys.APP_NAV_BAR_COLLAPSED] = obj.optBoolean("appNavBarCollapsed", false)
            if (obj.has("rememberLastLocation")) p[Keys.REMEMBER_LAST_LOCATION] = obj.optBoolean("rememberLastLocation", false)
            if (obj.has("keepScreenOnWhileReading")) p[Keys.KEEP_SCREEN_ON_WHILE_READING] = obj.optBoolean("keepScreenOnWhileReading", false)
            if (obj.has("showPageFrame")) p[Keys.SHOW_PAGE_FRAME] = obj.optBoolean("showPageFrame", false)
            if (obj.has("autoCheckFicsOnStartup")) p[Keys.AUTO_CHECK_FICS_ON_STARTUP] = obj.optBoolean("autoCheckFicsOnStartup", true)
            if (obj.has("autoOrganizeOnImport")) p[Keys.AUTO_ORGANIZE_ON_IMPORT] = obj.optBoolean("autoOrganizeOnImport", false)
            if (obj.has("pdfNaturalScrollVertical")) p[Keys.PDF_NATURAL_SCROLL_VERTICAL] = obj.optBoolean("pdfNaturalScrollVertical", true)
            if (obj.has("ocrLanguage")) p[Keys.OCR_LANGUAGE] = obj.optString("ocrLanguage").trim().ifBlank { "Português" }.take(40)

            SettingsBackupCodec.safeEnumName(obj, "defaultHighlightStyle", SettingsBackupCodec.highlightStyleNames)?.let { p[Keys.DEFAULT_HIGHLIGHT_STYLE] = it }
            SettingsBackupCodec.safeFloat(obj, "highlightOpacity", 0.2f, 1.0f)?.let { p[Keys.HIGHLIGHT_OPACITY] = it }
            obj.optJSONArray("customHighlightColors")?.let { arr ->
                val valid = buildList {
                    for (i in 0 until minOf(arr.length(), 40)) {
                        val c = arr.optJSONObject(i) ?: continue
                        val id = c.optString("id").trim()
                        val hex = c.optString("hex").trim()
                        if (id.isNotEmpty() && hex.isNotEmpty()) {
                            add(CustomHighlightColor(id = id, name = c.optString("name").ifBlank { "Cor Mista" }, hex = hex))
                        }
                    }
                }
                p[Keys.CUSTOM_HIGHLIGHT_COLORS] = encodeCustomColorsJson(valid)
            }

            SettingsBackupCodec.safeEnumName(obj, "audioNarrationMode", SettingsBackupCodec.narrationModeNames)?.let { p[Keys.NARRATION_MODE] = it }
            if (obj.has("audiobookPlayerMode")) p[Keys.AUDIOBOOK_PLAYER_MODE] = obj.optBoolean("audiobookPlayerMode", false)
            if (obj.has("audiobookPlayerShowText")) p[Keys.AUDIOBOOK_PLAYER_SHOW_TEXT] = obj.optBoolean("audiobookPlayerShowText", true)
            SettingsBackupCodec.safeEnumName(obj, "audiobookPlayerLayout", SettingsBackupCodec.audiobookLayoutNames)?.let { p[Keys.AUDIOBOOK_PLAYER_LAYOUT] = it }
            if (obj.has("showMiniPlayerOutsideReader")) p[Keys.SHOW_MINI_PLAYER_OUTSIDE_READER] = obj.optBoolean("showMiniPlayerOutsideReader", true)
            if (obj.has("ttsEnginePackage")) {
                val v = obj.optString("ttsEnginePackage").trim()
                if (v.isBlank()) p.remove(Keys.TTS_ENGINE) else p[Keys.TTS_ENGINE] = v
            }
            if (obj.has("ttsVoiceName")) {
                val v = obj.optString("ttsVoiceName").trim()
                if (v.isBlank()) p.remove(Keys.TTS_VOICE) else p[Keys.TTS_VOICE] = v
            }
            if (obj.has("ttsUseMicrosoftOnline")) p[Keys.TTS_USE_MICROSOFT_ONLINE] = obj.optBoolean("ttsUseMicrosoftOnline", false)
            if (obj.has("ttsOnlineBackend")) p[Keys.TTS_ONLINE_BACKEND] = if (obj.optString("ttsOnlineBackend").equals("MICROSOFT", true)) "MICROSOFT" else "RUST"
            if (obj.has("msNarrationVoiceShortName")) p[Keys.MS_NARRATION_VOICE] = obj.optString("msNarrationVoiceShortName").trim().ifBlank { "pt-BR-FranciscaNeural" }
            if (obj.has("msDialogueVoiceShortName")) p[Keys.MS_DIALOGUE_VOICE] = obj.optString("msDialogueVoiceShortName").trim().ifBlank { "pt-BR-AntonioNeural" }
            if (obj.has("ttsDialogueVoiceEnabled")) p[Keys.TTS_DIALOGUE_VOICE_ENABLED] = obj.optBoolean("ttsDialogueVoiceEnabled", false)
            if (obj.has("androidDialogueVoiceName")) {
                val v = obj.optString("androidDialogueVoiceName").trim()
                if (v.isBlank()) p.remove(Keys.ANDROID_DIALOGUE_VOICE) else p[Keys.ANDROID_DIALOGUE_VOICE] = v
            }
            if (obj.has("ttsNeuralOfflineEnabled")) p[Keys.TTS_NEURAL_OFFLINE_ENABLED] = obj.optBoolean("ttsNeuralOfflineEnabled", false)
            if (obj.has("ttsNeuralVoiceId")) p[Keys.TTS_NEURAL_VOICE_ID] = obj.optString("ttsNeuralVoiceId").trim().ifBlank { "paradee:pf_dora" }
            if (obj.has("ttsNeuralDialogueVoiceId")) {
                val v = obj.optString("ttsNeuralDialogueVoiceId").trim()
                if (v.isBlank()) p.remove(Keys.TTS_NEURAL_DIALOGUE_VOICE_ID) else p[Keys.TTS_NEURAL_DIALOGUE_VOICE_ID] = v
            }
            SettingsBackupCodec.safeFloat(obj, "ttsSpeechRate", 0.5f, 3.0f)?.let { p[Keys.TTS_RATE] = it }
            SettingsBackupCodec.safeFloat(obj, "ttsPitch", 0.5f, 2.0f)?.let { p[Keys.TTS_PITCH] = it }
            SettingsBackupCodec.safeEnumName(obj, "ttsVoiceQuality", SettingsBackupCodec.voiceQualityNames)?.let { p[Keys.TTS_VOICE_QUALITY] = it }
            SettingsBackupCodec.safeEnumName(obj, "ttsExpressiveness", SettingsBackupCodec.expressivenessNames)?.let { p[Keys.TTS_EXPRESSIVENESS] = it }
            if (obj.has("ttsSentencePauseMs")) p[Keys.TTS_SENTENCE_PAUSE_MS] = obj.optInt("ttsSentencePauseMs", 160).coerceIn(0, 1200)
            if (obj.has("ttsPreloadChapters")) p[Keys.TTS_PRELOAD_CHAPTERS] = obj.optBoolean("ttsPreloadChapters", true)
            if (obj.has("ttsPrefetchThreads")) p[Keys.TTS_PREFETCH_THREADS] = obj.optInt("ttsPrefetchThreads", 0).coerceIn(0, 8)
            if (obj.has("ttsReadFiguresAndTables")) p[Keys.TTS_READ_FIGURES_TABLES] = obj.optBoolean("ttsReadFiguresAndTables", true)
            if (obj.has("ttsFocusLockAutoEnabled")) p[Keys.TTS_FOCUS_LOCK_AUTO_ENABLED] = obj.optBoolean("ttsFocusLockAutoEnabled", false)
            if (obj.has("ttsFocusLockTimeoutSec")) p[Keys.TTS_FOCUS_LOCK_TIMEOUT_SEC] = obj.optInt("ttsFocusLockTimeoutSec", 15).coerceIn(5, 120)
            if (obj.has("ttsFocusLockDimScreen")) p[Keys.TTS_FOCUS_LOCK_DIM_SCREEN] = obj.optBoolean("ttsFocusLockDimScreen", true)
            if (obj.has("offlineAudioRetentionDays")) p[Keys.OFFLINE_AUDIO_RETENTION_DAYS] = obj.optInt("offlineAudioRetentionDays", 0).coerceIn(0, 365)
            if (obj.has("preferLiveVoiceOnMismatch")) p[Keys.PREFER_LIVE_VOICE_ON_MISMATCH] = obj.optBoolean("preferLiveVoiceOnMismatch", true)
            if (obj.has("ttsNotificationEnabled")) p[Keys.TTS_NOTIFICATION_ENABLED] = obj.optBoolean("ttsNotificationEnabled", true)
            obj.optJSONArray("pronunciationRules")?.let { arr ->
                val valid = buildList {
                    for (i in 0 until minOf(arr.length(), 200)) {
                        val r = arr.optJSONObject(i) ?: continue
                        val id = r.optString("id").trim()
                        val orig = r.optString("original").trim()
                        val repl = r.optString("replacement").trim()
                        if (id.isNotEmpty() && orig.isNotEmpty() && repl.isNotEmpty()) {
                            add(PronunciationRule(id = id, original = orig, replacement = repl, matchCase = r.optBoolean("matchCase", false)))
                        }
                    }
                }
                p[Keys.PRONUNCIATION_RULES] = encodePronunciationRulesJson(valid)
            }
            SettingsBackupCodec.safeStringList(obj, "skippedTtsWords", 200)?.let { list ->
                p[Keys.SKIPPED_TTS_WORDS_JSON] = JSONArray(list).toString()
            }

            if (obj.has("translationTargetLang")) p[Keys.TRANSLATION_LANG] = obj.optString("translationTargetLang").trim().ifBlank { "Português" }.take(40)
            SettingsBackupCodec.safeEnumName(obj, "translationDisplayMode", SettingsBackupCodec.displayModeNames)?.let { p[Keys.TRANSLATION_DISPLAY_MODE] = it }
            if (obj.has("preferredTranslatorEngine")) p[Keys.PREFERRED_TRANSLATOR_ENGINE] = obj.optString("preferredTranslatorEngine").trim().ifBlank { "AUTO" }.take(32)
            if (obj.has("preferredWordTranslatorEngine")) p[Keys.PREFERRED_WORD_TRANSLATOR_ENGINE] = obj.optString("preferredWordTranslatorEngine").trim().ifBlank { "AUTO" }.take(32)
            if (obj.has("preferredDictionarySource")) p[Keys.PREFERRED_DICTIONARY_SOURCE] = obj.optString("preferredDictionarySource").trim().ifBlank { "AUTO" }.take(32)
            if (obj.has("bilingualAutoVoice")) p[Keys.BILINGUAL_AUTO_VOICE] = obj.optBoolean("bilingualAutoVoice", true)
            if (obj.has("translatedMsVoiceShortName")) p[Keys.TRANSLATED_MS_VOICE] = obj.optString("translatedMsVoiceShortName").trim()
            if (obj.has("translatedAndroidVoiceName")) p[Keys.TRANSLATED_ANDROID_VOICE] = obj.optString("translatedAndroidVoiceName").trim()
            if (obj.has("translatedNeuralVoiceId")) p[Keys.TRANSLATED_NEURAL_VOICE] = obj.optString("translatedNeuralVoiceId").trim()
            if (obj.has("translatedDialogueVoiceEnabled")) p[Keys.TRANSLATED_DIALOGUE_VOICE_ENABLED] = obj.optBoolean("translatedDialogueVoiceEnabled", false)
            if (obj.has("translatedMsDialogueVoiceShortName")) p[Keys.TRANSLATED_MS_DIALOGUE_VOICE] = obj.optString("translatedMsDialogueVoiceShortName").trim()
            if (obj.has("translatedAndroidDialogueVoiceName")) p[Keys.TRANSLATED_ANDROID_DIALOGUE_VOICE] = obj.optString("translatedAndroidDialogueVoiceName").trim()
            if (obj.has("translatedNeuralDialogueVoiceId")) p[Keys.TRANSLATED_NEURAL_DIALOGUE_VOICE] = obj.optString("translatedNeuralDialogueVoiceId").trim()
            if (obj.has("languageHideTranslationUntilTap")) p[Keys.LANGUAGE_HIDE_TRANSLATION_UNTIL_TAP] = obj.optBoolean("languageHideTranslationUntilTap", false)
            if (obj.has("languageShadowingPauseMs")) p[Keys.LANGUAGE_SHADOWING_PAUSE_MS] = obj.optInt("languageShadowingPauseMs", 0).coerceIn(0, 8000)
            SettingsBackupCodec.safeFloat(obj, "languageOriginalSpeechRateMul", 0.6f, 1.4f)?.let { p[Keys.LANGUAGE_ORIGINAL_RATE_MUL] = it }
            SettingsBackupCodec.safeFloat(obj, "languageTranslationSpeechRateMul", 0.6f, 1.4f)?.let { p[Keys.LANGUAGE_TRANSLATION_RATE_MUL] = it }
            if (obj.has("languageBilingualCyclePattern")) p[Keys.LANGUAGE_BILINGUAL_CYCLE_PATTERN] = obj.optString("languageBilingualCyclePattern").trim().ifBlank { "ORIG_TRANS" }
            if (obj.has("languageSentenceRepeatCount")) p[Keys.LANGUAGE_SENTENCE_REPEAT_COUNT] = obj.optInt("languageSentenceRepeatCount", 1).coerceIn(1, 5)
            if (obj.has("languageHighlightSavedWords")) p[Keys.LANGUAGE_HIGHLIGHT_SAVED_WORDS] = obj.optBoolean("languageHighlightSavedWords", true)

            if (obj.has("readingDailyGoalMinutes")) p[Keys.READING_DAILY_GOAL_MINUTES] = obj.optInt("readingDailyGoalMinutes", 20).coerceIn(5, 360)
            if (obj.has("readingDailyGoalChapters")) p[Keys.READING_DAILY_GOAL_CHAPTERS] = obj.optInt("readingDailyGoalChapters", 1).coerceIn(1, 30)
            if (obj.has("readingGoalUnit")) p[Keys.READING_GOAL_UNIT] = if (obj.optString("readingGoalUnit").equals("CHAPTERS", true)) "CHAPTERS" else "MINUTES"
            if (obj.has("readingRestDaysMask")) p[Keys.READING_REST_DAYS_MASK] = obj.optInt("readingRestDaysMask", 0) and 0b1111111
            SettingsBackupCodec.safeStringList(obj, "readingRestDateKeys", 366)?.let { list ->
                p[Keys.READING_REST_DATE_KEYS_JSON] = JSONArray(list).toString()
            }
            if (obj.has("annualReadingGoalBooks")) p[Keys.ANNUAL_READING_GOAL_BOOKS] = obj.optInt("annualReadingGoalBooks", 12).coerceIn(1, 365)
        }
        // Keep boot prefs aligned right away for cold-start theme/layout/tabs.
        bootPrefs.edit().apply {
            SettingsBackupCodec.safeEnumName(obj, "themeMode", SettingsBackupCodec.themeModeNames)?.let { putString(BOOT_THEME_MODE, it) }
            SettingsBackupCodec.safeEnumName(obj, "accentColor", SettingsBackupCodec.accentColorNames)?.let { putString(BOOT_ACCENT_COLOR, it) }
            SettingsBackupCodec.safeEnumName(obj, "readerLayoutStyle", SettingsBackupCodec.layoutStyleNames)?.let { putString(BOOT_LAYOUT_STYLE, it) }
            if (obj.has("appTabPosition")) {
                putString(BOOT_TAB_POSITION, AppTabPosition.fromPersisted(obj.optString("appTabPosition")).name)
            }
            SettingsBackupCodec.safeEnumName(obj, "appIconPack", SettingsBackupCodec.iconPackNames)?.let { putString(BOOT_ICON_PACK, it) }
            SettingsBackupCodec.safeEnumName(obj, "appBrandIconStyle", SettingsBackupCodec.brandIconStyleNames)?.let { putString(BOOT_BRAND_ICON_STYLE, it) }
            SettingsBackupCodec.safeEnumName(obj, "playerVisualStyle", SettingsBackupCodec.playerStyleNames)?.let { putString(BOOT_PLAYER_STYLE, it) }
            SettingsBackupCodec.safeEnumName(obj, "libraryLayoutMode", SettingsBackupCodec.libraryLayoutNames)?.let { putString(BOOT_LIBRARY_LAYOUT, it) }
            SettingsBackupCodec.safeEnumName(obj, "uiFontOption", SettingsBackupCodec.uiFontNames)?.let { putString(BOOT_UI_FONT_OPTION, it) }
            SettingsBackupCodec.safeFloat(obj, "uiFontScale", 0.75f, 1.45f)?.let { putFloat(BOOT_UI_FONT_SCALE, it) }
            SettingsBackupCodec.safeFloat(obj, "uiIconScale", 0.75f, 1.45f)?.let { putFloat(BOOT_UI_ICON_SCALE, it) }
            if (obj.has("appNavBarCollapsed")) putBoolean(BOOT_NAV_COLLAPSED, obj.optBoolean("appNavBarCollapsed", false))
            if (obj.has("rememberLastLocation")) putBoolean(BOOT_REMEMBER_LAST_LOC, obj.optBoolean("rememberLastLocation", false))
        }.apply()
        return true
    }

    suspend fun setReadingGoal(goalMinutes: Int, goalChapters: Int, goalUnit: String) {
        context.readerDataStore.edit {
            it[Keys.READING_DAILY_GOAL_MINUTES] = goalMinutes.coerceIn(5, 360)
            it[Keys.READING_DAILY_GOAL_CHAPTERS] = goalChapters.coerceIn(1, 30)
            it[Keys.READING_GOAL_UNIT] = if (goalUnit.equals("CHAPTERS", ignoreCase = true)) "CHAPTERS" else "MINUTES"
        }
    }

    suspend fun setReadingRestDaysMask(mask: Int) {
        context.readerDataStore.edit {
            it[Keys.READING_REST_DAYS_MASK] = mask and 0b1111111
        }
    }

    suspend fun toggleReadingRestDateKey(dayKey: String) {
        val clean = dayKey.trim()
        if (clean.isEmpty()) return
        context.readerDataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.READING_REST_DATE_KEYS_JSON]).toMutableSet()
            if (!current.add(clean)) current.remove(clean)
            prefs[Keys.READING_REST_DATE_KEYS_JSON] = encodeStringListJson(current.sorted().takeLast(400))
        }
    }

    suspend fun setAnnualReadingGoalBooks(targetBooks: Int) {
        context.readerDataStore.edit {
            it[Keys.ANNUAL_READING_GOAL_BOOKS] = targetBooks.coerceIn(1, 365)
        }
    }

    suspend fun restoreReadingHabitPreferences(
        dailyGoalMinutes: Int,
        dailyGoalChapters: Int,
        goalUnit: String,
        restDaysMask: Int,
        restDateKeys: Set<String>,
        annualGoalBooks: Int
    ) {
        context.readerDataStore.edit { prefs ->
            prefs[Keys.READING_DAILY_GOAL_MINUTES] = dailyGoalMinutes.coerceIn(5, 360)
            prefs[Keys.READING_DAILY_GOAL_CHAPTERS] = dailyGoalChapters.coerceIn(1, 30)
            prefs[Keys.READING_GOAL_UNIT] = if (goalUnit.equals("CHAPTERS", ignoreCase = true)) "CHAPTERS" else "MINUTES"
            prefs[Keys.READING_REST_DAYS_MASK] = restDaysMask and 0b1111111
            prefs[Keys.READING_REST_DATE_KEYS_JSON] = encodeStringListJson(restDateKeys.sorted().takeLast(400))
            prefs[Keys.ANNUAL_READING_GOAL_BOOKS] = annualGoalBooks.coerceIn(1, 365)
        }
    }

    private fun parseStringListJson(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringListJson(list: List<String>): String {
        val arr = org.json.JSONArray()
        list.forEach { if (it.isNotBlank()) arr.put(it.trim()) }
        return arr.toString()
    }

    private fun parseGeminiKeysJson(raw: String?): List<GeminiApiKeyEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val label = obj.optString("label").trim()
                    val key = obj.optString("key").trim()
                    if (id.isNotEmpty() && key.isNotEmpty()) {
                        add(
                            GeminiApiKeyEntry(
                                id = id,
                                label = label.ifBlank { "Chave ${size + 1}" },
                                key = key
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeGeminiKeysJson(list: List<GeminiApiKeyEntry>): String {
        val arr = JSONArray()
        list.forEach { entry ->
            if (entry.key.isNotBlank()) {
                arr.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("label", entry.label.trim().ifBlank { "Chave Gemini" })
                        put("key", entry.key.trim())
                    }
                )
            }
        }
        return arr.toString()
    }

    private fun readOrHydrateGeminiKeys(prefs: androidx.datastore.preferences.core.Preferences): MutableList<GeminiApiKeyEntry> {
        val parsed = parseGeminiKeysJson(prefs[Keys.AI_GEMINI_KEYS_JSON]).toMutableList()
        if (parsed.isEmpty()) {
            val apiMap = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON])
            val legacy = apiMap[AiProviderOption.GEMINI_API.name]?.trim().orEmpty()
            if (legacy.isNotEmpty()) {
                parsed.add(GeminiApiKeyEntry("legacy_gemini", "Chave Principal", legacy))
            }
        }
        return parsed
    }

    suspend fun setAiProvider(provider: AiProviderOption) {
        context.readerDataStore.edit { it[Keys.AI_PROVIDER] = provider.name }
    }

    suspend fun setAiApiKey(provider: AiProviderOption, key: String) {
        context.readerDataStore.edit { prefs ->
            val current = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON]).toMutableMap()
            val clean = key.trim()
            if (clean.isEmpty()) current.remove(provider.name) else current[provider.name] = clean
            prefs[Keys.AI_API_KEYS_JSON] = encodeStringMapJson(current)

            if (provider == AiProviderOption.GEMINI_API) {
                val keys = readOrHydrateGeminiKeys(prefs)
                val activeId = prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID].orEmpty()
                val activeIdx = keys.indexOfFirst { it.id == activeId }.let { if (it >= 0) it else 0 }
                if (clean.isEmpty()) {
                    if (keys.isNotEmpty() && activeIdx in keys.indices) {
                        keys.removeAt(activeIdx)
                    }
                    val nextActive = keys.firstOrNull()
                    prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
                    prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = nextActive?.id.orEmpty()
                    if (nextActive != null) {
                        current[AiProviderOption.GEMINI_API.name] = nextActive.key
                        prefs[Keys.AI_API_KEYS_JSON] = encodeStringMapJson(current)
                    }
                } else if (keys.isEmpty()) {
                    val newId = "gem_${java.util.UUID.randomUUID().toString().replace("-", "").take(10)}"
                    keys.add(GeminiApiKeyEntry(newId, "Chave Principal", clean))
                    prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
                    prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = newId
                } else {
                    val target = keys[activeIdx]
                    keys[activeIdx] = target.copy(key = clean)
                    prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
                    prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = target.id
                }
            }
        }
    }

    suspend fun addGeminiApiKey(label: String, key: String, selectAsActive: Boolean = true) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        context.readerDataStore.edit { prefs ->
            val keys = readOrHydrateGeminiKeys(prefs)
            val existingIdx = keys.indexOfFirst { it.key == cleanKey }
            val resolvedEntry = if (existingIdx >= 0) {
                val existing = keys[existingIdx]
                val updatedLabel = label.trim().ifBlank { existing.label }
                existing.copy(label = updatedLabel).also { keys[existingIdx] = it }
            } else {
                val defaultLabel = when (keys.size) {
                    0 -> "Chave Principal"
                    1 -> "Chave Reserva"
                    else -> "Chave ${keys.size + 1}"
                }
                val resolvedLabel = label.trim().ifBlank { defaultLabel }
                val newId = "gem_${java.util.UUID.randomUUID().toString().replace("-", "").take(10)}"
                GeminiApiKeyEntry(id = newId, label = resolvedLabel, key = cleanKey).also { keys.add(it) }
            }
            val currentActiveId = prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID].orEmpty()
            val nextActiveId = if (selectAsActive || currentActiveId.isBlank() || keys.none { it.id == currentActiveId }) {
                resolvedEntry.id
            } else {
                currentActiveId
            }
            prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
            prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = nextActiveId
            val activeKey = keys.firstOrNull { it.id == nextActiveId }?.key ?: cleanKey
            val current = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON]).toMutableMap()
            current[AiProviderOption.GEMINI_API.name] = activeKey
            prefs[Keys.AI_API_KEYS_JSON] = encodeStringMapJson(current)
        }
    }

    suspend fun selectActiveGeminiApiKey(entryId: String) {
        context.readerDataStore.edit { prefs ->
            val keys = readOrHydrateGeminiKeys(prefs)
            val selected = keys.firstOrNull { it.id == entryId } ?: return@edit
            prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
            prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = selected.id
            val current = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON]).toMutableMap()
            current[AiProviderOption.GEMINI_API.name] = selected.key
            prefs[Keys.AI_API_KEYS_JSON] = encodeStringMapJson(current)
        }
    }

    suspend fun removeGeminiApiKey(entryId: String) {
        context.readerDataStore.edit { prefs ->
            val keys = readOrHydrateGeminiKeys(prefs).filterNot { it.id == entryId }
            val prevActive = prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID].orEmpty()
            val nextActive = keys.firstOrNull { it.id == prevActive } ?: keys.firstOrNull()
            prefs[Keys.AI_GEMINI_KEYS_JSON] = encodeGeminiKeysJson(keys)
            prefs[Keys.AI_ACTIVE_GEMINI_KEY_ID] = nextActive?.id.orEmpty()
            val current = parseStringMapJson(prefs[Keys.AI_API_KEYS_JSON]).toMutableMap()
            if (nextActive != null) {
                current[AiProviderOption.GEMINI_API.name] = nextActive.key
            } else {
                current.remove(AiProviderOption.GEMINI_API.name)
            }
            prefs[Keys.AI_API_KEYS_JSON] = encodeStringMapJson(current)
        }
    }

    suspend fun setAiModelOverride(provider: AiProviderOption, model: String) {
        context.readerDataStore.edit { prefs ->
            val current = parseStringMapJson(prefs[Keys.AI_MODEL_OVERRIDES_JSON]).toMutableMap()
            val clean = model.trim()
            if (clean.isEmpty()) current.remove(provider.name) else current[provider.name] = clean
            prefs[Keys.AI_MODEL_OVERRIDES_JSON] = encodeStringMapJson(current)
        }
    }

    suspend fun setAiCustomBaseUrl(baseUrl: String) {
        context.readerDataStore.edit { it[Keys.AI_CUSTOM_BASE_URL] = baseUrl.trim() }
    }

    suspend fun upsertPronunciationRule(rule: PronunciationRule) {
        val cleanOrig = rule.original.trim()
        val cleanRepl = rule.replacement.trim()
        if (cleanOrig.isEmpty() || cleanRepl.isEmpty()) return
        context.readerDataStore.edit { prefs ->
            val current = parsePronunciationRulesJson(prefs[Keys.PRONUNCIATION_RULES]).toMutableList()
            val idx = current.indexOfFirst { it.id == rule.id || it.original.equals(cleanOrig, ignoreCase = !rule.matchCase) }
            val normalized = rule.copy(original = cleanOrig, replacement = cleanRepl)
            if (idx >= 0) current[idx] = normalized else current.add(0, normalized)
            prefs[Keys.PRONUNCIATION_RULES] = encodePronunciationRulesJson(current)
        }
    }

    suspend fun removePronunciationRule(ruleId: String) {
        context.readerDataStore.edit { prefs ->
            val filtered = parsePronunciationRulesJson(prefs[Keys.PRONUNCIATION_RULES]).filterNot { it.id == ruleId }
            prefs[Keys.PRONUNCIATION_RULES] = encodePronunciationRulesJson(filtered)
        }
    }

    private fun parsePronunciationRulesJson(raw: String?): List<PronunciationRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val orig = obj.optString("original")
                    val repl = obj.optString("replacement")
                    if (id.isNotBlank() && orig.isNotBlank() && repl.isNotBlank()) {
                        add(
                            PronunciationRule(
                                id = id,
                                original = orig,
                                replacement = repl,
                                matchCase = obj.optBoolean("matchCase", false)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodePronunciationRulesJson(list: List<PronunciationRule>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("original", item.original)
                    put("replacement", item.replacement)
                    put("matchCase", item.matchCase)
                }
            )
        }
        return arr.toString()
    }

    private fun parseMarkStylesJson(raw: String?): Map<String, HighlightMarkStyle> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, HighlightMarkStyle.fromKey(obj.optString(k)))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeMarkStylesJson(map: Map<String, HighlightMarkStyle>): String {
        val obj = JSONObject()
        map.forEach { (id, style) -> obj.put(id, style.key) }
        return obj.toString()
    }

    private fun parseCustomColorsJson(raw: String?): List<CustomHighlightColor> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val name = item.optString("name")
                    val hex = item.optString("hex")
                    if (id.isNotBlank() && hex.isNotBlank()) {
                        add(CustomHighlightColor(id = id, name = name.ifBlank { "Cor Mista" }, hex = hex))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeCustomColorsJson(list: List<CustomHighlightColor>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("hex", item.hex)
                }
            )
        }
        return arr.toString()
    }

    private fun parseStringMapJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (v.isNotBlank()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun normalizeLegacyGeminiModelOverrides(overrides: Map<String, String>): Map<String, String> {
        if (overrides.isEmpty()) return overrides
        val retiredGeminiModels = setOf(
            "gemini-2.5-flash",
            "models/gemini-2.5-flash",
            "gemini-2.5-pro",
            "models/gemini-2.5-pro",
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite",
            "gemini-1.5-flash",
            "gemini-1.5-pro"
        )
        return overrides.mapValues { (providerName, modelId) ->
            if ((providerName == AiProviderOption.GEMINI_API.name ||
                    providerName == AiProviderOption.FIREBASE_GEMINI.name) &&
                retiredGeminiModels.contains(modelId.trim().lowercase())
            ) {
                "gemini-3.5-flash-lite"
            } else {
                modelId
            }
        }
    }

    suspend fun setLastListenedPosition(
        bookId: String,
        chapterIndex: Int,
        charOffset: Int,
        updatedAtMillis: Long = System.currentTimeMillis()
    ) {
        if (bookId.isBlank()) return
        context.readerDataStore.edit { prefs ->
            val current = parseListenedPositionsJson(prefs[Keys.LAST_LISTENED_POSITIONS_JSON]).toMutableMap()
            current[bookId] = BookListenedPosition(
                bookId = bookId,
                chapterIndex = chapterIndex.coerceAtLeast(0),
                charOffset = charOffset.coerceAtLeast(0),
                updatedAtMillis = updatedAtMillis
            )
            val trimmed = if (current.size > 200) {
                current.values
                    .sortedByDescending { it.updatedAtMillis }
                    .take(200)
                    .associateBy { it.bookId }
            } else {
                current
            }
            prefs[Keys.LAST_LISTENED_POSITIONS_JSON] = encodeListenedPositionsJson(trimmed)
        }
    }

    suspend fun saveVoiceProfileForBook(profile: BookVoiceProfile) {
        if (profile.bookId.isBlank()) return
        context.readerDataStore.edit { prefs ->
            val current = parseBookVoiceProfilesJson(prefs[Keys.BOOK_VOICE_PROFILES_JSON]).toMutableMap()
            current[profile.bookId] = profile.copy(
                ttsOnlineBackend = if (profile.ttsOnlineBackend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
            )
            val trimmed = if (current.size > 200) {
                current.values
                    .sortedByDescending { it.updatedAtMillis }
                    .take(200)
                    .associateBy { it.bookId }
            } else {
                current
            }
            prefs[Keys.BOOK_VOICE_PROFILES_JSON] = encodeBookVoiceProfilesJson(trimmed)
        }
    }

    suspend fun applyVoiceProfileGlobally(profile: BookVoiceProfile) {
        val cleanBackend = if (profile.ttsOnlineBackend.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
        context.readerDataStore.edit { prefs ->
            prefs[Keys.TTS_USE_MICROSOFT_ONLINE] = profile.ttsUseMicrosoftOnline
            prefs[Keys.TTS_ONLINE_BACKEND] = cleanBackend
            if (profile.ttsEnginePackage.isNullOrBlank()) prefs.remove(Keys.TTS_ENGINE)
            else prefs[Keys.TTS_ENGINE] = profile.ttsEnginePackage
            if (profile.ttsVoiceName.isNullOrBlank()) prefs.remove(Keys.TTS_VOICE)
            else prefs[Keys.TTS_VOICE] = profile.ttsVoiceName
            prefs[Keys.MS_NARRATION_VOICE] = profile.msNarrationVoiceShortName.ifBlank { "pt-BR-FranciscaNeural" }
            prefs[Keys.MS_DIALOGUE_VOICE] = profile.msDialogueVoiceShortName.ifBlank { "pt-BR-AntonioNeural" }
            prefs[Keys.TTS_DIALOGUE_VOICE_ENABLED] = profile.ttsDialogueVoiceEnabled
            if (profile.androidDialogueVoiceName.isNullOrBlank()) prefs.remove(Keys.ANDROID_DIALOGUE_VOICE)
            else prefs[Keys.ANDROID_DIALOGUE_VOICE] = profile.androidDialogueVoiceName
            prefs[Keys.TTS_NEURAL_OFFLINE_ENABLED] = profile.ttsNeuralOfflineEnabled
            prefs[Keys.TTS_NEURAL_VOICE_ID] = profile.ttsNeuralVoiceId.ifBlank { "paradee:pf_dora" }
            if (profile.ttsNeuralDialogueVoiceId.isNullOrBlank()) prefs.remove(Keys.TTS_NEURAL_DIALOGUE_VOICE_ID)
            else prefs[Keys.TTS_NEURAL_DIALOGUE_VOICE_ID] = profile.ttsNeuralDialogueVoiceId
        }
    }

    private fun encodeStringMapJson(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    companion object {
        private const val BOOT_PREFS_NAME = "glowreader_boot_prefs"
        private const val BOOT_THEME_MODE = "theme_mode"
        private const val BOOT_ACCENT_COLOR = "accent_color"
        private const val BOOT_LAYOUT_STYLE = "reader_layout_style"
        private const val BOOT_TAB_POSITION = "app_tab_position"
        private const val BOOT_ICON_PACK = "app_icon_pack"
        private const val BOOT_BRAND_ICON_STYLE = "app_brand_icon_style"
        private const val BOOT_PLAYER_STYLE = "player_visual_style"
        private const val BOOT_LIBRARY_LAYOUT = "library_layout_mode"
        private const val BOOT_UI_FONT_OPTION = "ui_font_option"
        private const val BOOT_UI_FONT_SCALE = "ui_font_scale"
        private const val BOOT_UI_ICON_SCALE = "ui_icon_scale"
        private const val BOOT_NAV_COLLAPSED = "app_nav_bar_collapsed"
        private const val BOOT_REMEMBER_LAST_LOC = "remember_last_location"
        private const val BOOT_LAST_APP_TAB = "last_app_tab"
        private const val BOOT_LAST_BOOK_ID = "last_book_id"
        private const val BOOT_LAST_COVER_HEX = "last_book_cover_hex"

        fun parseListenedPositionsJson(raw: String?): Map<String, BookListenedPosition> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val bookId = keys.next()
                        val item = obj.optJSONObject(bookId) ?: continue
                        val chIdx = item.optInt("ch", -1)
                        val off = item.optInt("off", 0)
                        val ts = item.optLong("ts", 0L)
                        if (bookId.isNotBlank() && chIdx >= 0) {
                            put(
                                bookId,
                                BookListenedPosition(
                                    bookId = bookId,
                                    chapterIndex = chIdx,
                                    charOffset = off.coerceAtLeast(0),
                                    updatedAtMillis = ts
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        }

        fun encodeListenedPositionsJson(map: Map<String, BookListenedPosition>): String {
            val obj = JSONObject()
            map.forEach { (bookId, pos) ->
                obj.put(
                    bookId,
                    JSONObject().apply {
                        put("ch", pos.chapterIndex.coerceAtLeast(0))
                        put("off", pos.charOffset.coerceAtLeast(0))
                        put("ts", pos.updatedAtMillis)
                    }
                )
            }
            return obj.toString()
        }

        fun resolveMostRecentPosition(
            readChapterIndex: Int,
            readCharOffset: Int,
            readUpdatedAtMillis: Long,
            listened: BookListenedPosition?
        ): Pair<Int, Int> {
            if (listened != null && listened.updatedAtMillis > readUpdatedAtMillis) {
                return listened.chapterIndex.coerceAtLeast(0) to listened.charOffset.coerceAtLeast(0)
            }
            return readChapterIndex.coerceAtLeast(0) to readCharOffset.coerceAtLeast(0)
        }

        fun parseBookVoiceProfilesJson(raw: String?): Map<String, BookVoiceProfile> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val bookId = keys.next()
                        val item = obj.optJSONObject(bookId) ?: continue
                        if (bookId.isBlank()) continue
                        val backendRaw = item.optString("backend", "RUST")
                        val backend = if (backendRaw.equals("MICROSOFT", ignoreCase = true)) "MICROSOFT" else "RUST"
                        put(
                            bookId,
                            BookVoiceProfile(
                                bookId = bookId,
                                ttsUseMicrosoftOnline = item.optBoolean("online", false),
                                ttsOnlineBackend = backend,
                                ttsEnginePackage = item.optString("enginePkg").takeIf { it.isNotBlank() },
                                ttsVoiceName = item.optString("androidVoice").takeIf { it.isNotBlank() },
                                msNarrationVoiceShortName = item.optString("msNar").ifBlank { "pt-BR-FranciscaNeural" },
                                msDialogueVoiceShortName = item.optString("msDia").ifBlank { "pt-BR-AntonioNeural" },
                                ttsDialogueVoiceEnabled = item.optBoolean("diaEnabled", false),
                                androidDialogueVoiceName = item.optString("androidDiaVoice").takeIf { it.isNotBlank() },
                                ttsNeuralOfflineEnabled = item.optBoolean("neuralOffline", false),
                                ttsNeuralVoiceId = item.optString("neuralVoice").ifBlank { "paradee:pf_dora" },
                                ttsNeuralDialogueVoiceId = item.optString("neuralDiaVoice").takeIf { it.isNotBlank() },
                                updatedAtMillis = item.optLong("ts", 0L)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyMap())
        }

        fun encodeBookVoiceProfilesJson(map: Map<String, BookVoiceProfile>): String {
            val obj = JSONObject()
            map.forEach { (bookId, profile) ->
                obj.put(
                    bookId,
                    JSONObject().apply {
                        put("online", profile.ttsUseMicrosoftOnline)
                        put("backend", profile.ttsOnlineBackend)
                        put("enginePkg", profile.ttsEnginePackage.orEmpty())
                        put("androidVoice", profile.ttsVoiceName.orEmpty())
                        put("msNar", profile.msNarrationVoiceShortName)
                        put("msDia", profile.msDialogueVoiceShortName)
                        put("diaEnabled", profile.ttsDialogueVoiceEnabled)
                        put("androidDiaVoice", profile.androidDialogueVoiceName.orEmpty())
                        put("neuralOffline", profile.ttsNeuralOfflineEnabled)
                        put("neuralVoice", profile.ttsNeuralVoiceId)
                        put("neuralDiaVoice", profile.ttsNeuralDialogueVoiceId.orEmpty())
                        put("ts", profile.updatedAtMillis)
                    }
                )
            }
            return obj.toString()
        }
    }
}

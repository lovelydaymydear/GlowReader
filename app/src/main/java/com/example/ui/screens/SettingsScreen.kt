package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.local.AiProviderOption
import com.example.data.local.AudioNarrationMode
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.ReaderTextAlign
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.engine.AudioPlaybackUiState
import com.example.engine.OfflineAudioMetadataStore
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.components.HighlightColorAndMixerCard
import com.example.ui.components.LayoutThemePickerSection
import com.example.ui.sheets.AndroidVoicePickerBottomSheet
import com.example.ui.sheets.MsVoicePickerBottomSheet
import com.example.ui.sheets.NeuralOfflineVoicesSection
import com.example.ui.sheets.NeuralVoiceActions
import com.example.ui.sheets.PronunciationRulesEditorDialog
import com.example.ui.sheets.SleepTimerSheet
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.UiFontOption
import com.example.ui.theme.deriveBookCoverAccents
import com.example.ui.theme.deriveBookCoverPalette
import com.example.ui.theme.safeRoundToInt
import com.example.ui.theme.scaledIconSize
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    isSignedIn: Boolean,
    userEmail: String?,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    activeBookCoverHex: String? = null,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    aiTestState: AiTaskState<String> = AiTaskState.Idle,
    onSelectTheme: (ReaderThemeMode) -> Unit,
    onSelectAccentColor: (AccentColorOption) -> Unit,
    onDefaultHighlightStyleChange: (HighlightMarkStyle) -> Unit = {},
    onHighlightOpacityChange: (Float) -> Unit = {},
    onAddCustomHighlightColor: (String, String) -> Unit = { _, _ -> },
    onRemoveCustomHighlightColor: (String) -> Unit = {},
    onReadingModeChange: (ReaderReadingMode) -> Unit,
    onReaderLayoutStyleChange: (ReaderLayoutStyle) -> Unit,
    onAppTabPositionChange: (AppTabPosition) -> Unit = {},
    onAppIconPackChange: (AppIconPack) -> Unit = {},
    onAppBrandIconStyleChange: (AppBrandIconStyle) -> Unit = {},
    onPlayerVisualStyleChange: (PlayerVisualStyle) -> Unit = {},
    onAutoHideTabsOnReadChange: (Boolean) -> Unit,
    onRememberLastLocationChange: (Boolean) -> Unit = {},
    onTapWordQuickMenuChange: (Boolean) -> Unit,
    onShowPageFrameChange: (Boolean) -> Unit,
    onKeepScreenOnWhileReadingChange: (Boolean) -> Unit = {},
    onSelectFont: (ReaderFontOption) -> Unit,
    onUiFontOptionChange: (UiFontOption) -> Unit = {},
    onUiFontScaleChange: (Float) -> Unit = {},
    onUiIconScaleChange: (Float) -> Unit = {},
    onTextAlignChange: (ReaderTextAlign) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onLetterSpacingChange: (Float) -> Unit,
    onParagraphSpacingChange: (Float) -> Unit = {},
    onHorizontalPaddingChange: (Float) -> Unit,
    onBoldTextChange: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Float) -> Unit,
    onAudioNarrationModeChange: (AudioNarrationMode) -> Unit,
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit = {},
    onTranslationLangChange: (String) -> Unit,
    onAiProviderChange: (AiProviderOption) -> Unit = {},
    onAiApiKeyChange: (AiProviderOption, String) -> Unit = { _, _ -> },
    onAddGeminiApiKey: (String, String) -> Unit = { _, _ -> },
    onSelectActiveGeminiApiKey: (String) -> Unit = {},
    onRemoveGeminiApiKey: (String) -> Unit = {},
    onAiModelChange: (AiProviderOption, String) -> Unit = { _, _ -> },
    onAiCustomBaseUrlChange: (String) -> Unit = {},
    onTestAiConnection: () -> Unit = {},
    onLibraryLayoutChange: (LibraryLayoutMode) -> Unit,
    onLibraryGridColumnsChange: (Int) -> Unit = {},
    onHomeTitleChange: (String) -> Unit = {},
    onToggleShowHeroOnHome: (Boolean) -> Unit,
    onToggleShowHomeStatsBar: (Boolean) -> Unit = {},
    onToggleShowHomeSearchBar: (Boolean) -> Unit = {},
    onToggleShowHomeFilterChips: (Boolean) -> Unit = {},
    onMoveHomeSection: (HomeSectionType, Int) -> Unit = { _, _ -> },
    onResetHomeCustomization: () -> Unit = {},
    onToggleShowProgressOnCovers: (Boolean) -> Unit,
    onAudiobookPlayerModeChange: (Boolean) -> Unit = {},
    onAudiobookPlayerLayoutChange: (AudiobookPlayerLayout) -> Unit = {},
    onAudiobookPlayerShowTextChange: (Boolean) -> Unit = {},
    onShowMiniPlayerOutsideReaderChange: (Boolean) -> Unit = {},
    onAutoCheckFicsChange: (Boolean) -> Unit = {},
    onAutoOrganizeChange: (Boolean) -> Unit = {},
    onSwitchTtsEngine: (String) -> Unit,
    onSelectTtsVoice: (String) -> Unit,
    onTtsUseMicrosoftOnlineChange: (Boolean) -> Unit = {},
    onTtsOnlineBackendChange: (String) -> Unit = {},
    onTtsNeuralOfflineChange: (Boolean) -> Unit = {},
    neuralVoiceActions: NeuralVoiceActions = NeuralVoiceActions(),
    translationVoiceActions: com.example.ui.sheets.TranslationVoiceActions = com.example.ui.sheets.TranslationVoiceActions(),
    onSelectMsNarrationVoice: (String) -> Unit = {},
    onSelectMsDialogueVoice: (String) -> Unit = {},
    onTtsDialogueVoiceEnabledChange: (Boolean) -> Unit = {},
    onSelectAndroidDialogueVoice: (String?) -> Unit = {},
    onRefreshMsVoices: () -> Unit = {},
    onPreviewVoice: (Boolean) -> Unit = {},
    onPreviewMsVoice: (String, String) -> Unit = { _, _ -> },
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onTtsNotificationChange: (Boolean) -> Unit = {},
    onTtsReadFiguresAndTablesChange: (Boolean) -> Unit = {},
    onTtsVoiceQualityChange: (TtsVoiceQuality) -> Unit = {},
    onTtsExpressivenessChange: (TtsExpressiveness) -> Unit = {},
    onTtsSentencePauseMsChange: (Int) -> Unit = {},
    onTtsPreloadChaptersChange: (Boolean) -> Unit = {},
    onTtsPrefetchThreadsChange: (Int) -> Unit = {},
    onTtsFocusLockAutoEnabledChange: (Boolean) -> Unit = {},
    onTtsFocusLockTimeoutSecChange: (Int) -> Unit = {},
    onTtsFocusLockDimScreenChange: (Boolean) -> Unit = {},
    totalOfflineAudioBytes: Long = 0L,
    onOfflineAudioRetentionDaysChange: (Int) -> Unit = {},
    onPreferLiveVoiceOnMismatchChange: (Boolean) -> Unit = {},
    onClearAllOfflineAudio: () -> Unit = {},
    onUpsertPronunciationRule: (String, String, Boolean, String?) -> Unit = { _, _, _, _ -> },
    onRemovePronunciationRule: (String) -> Unit = {},
    onPreviewPronunciation: (String) -> Unit = {},
    onStartSleepMinutes: (Int) -> Unit = {},
    onStartSleepChapters: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onPreferredTranslatorEngineChange: (String) -> Unit = {},
    onPreferredWordTranslatorEngineChange: (String) -> Unit = {},
    onBilingualAutoVoiceChange: (Boolean) -> Unit = {},
    onAddSkippedTtsWord: (String) -> Unit = {},
    onRemoveSkippedTtsWord: (String) -> Unit = {},
    onClearSkippedTtsWords: () -> Unit = {},
    onCloudSyncBooksChange: (Boolean) -> Unit = {},
    onCloudSyncProgressChange: (Boolean) -> Unit = {},
    onCloudSyncHighlightsChange: (Boolean) -> Unit = {},
    onCloudSyncHistoryChange: (Boolean) -> Unit = {},
    onCloudSyncSettingsChange: (Boolean) -> Unit = {},
    lastBackupInfo: com.example.data.local.SettingsBackupCodec.LastBackupInfo? = null,
    pendingSettingsConflict: com.example.data.local.SettingsBackupCodec.PendingSettingsConflict? = null,
    onKeepLocalSettingsConflict: () -> Unit = {},
    onUseCloudSettingsConflict: () -> Unit = {},
    onSignInClick: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit = {},
    onOpenWebDavSync: () -> Unit = {},
    onExportJsonBackup: () -> Unit = {},
    onImportJsonBackup: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val languages = listOf("Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano")
    var showPronunciationDialog by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showConfirmClearOfflineAudio by remember { mutableStateOf(false) }
    var showConfirmDeleteAccount by remember { mutableStateOf(false) }
    var showMsNarrationPicker by remember { mutableStateOf(false) }
    var showMsDialoguePicker by remember { mutableStateOf(false) }
    var showAndroidNarrationPicker by remember { mutableStateOf(false) }
    var showAndroidDialoguePicker by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }

    val selectedProvider = preferences.aiSettings.provider
    val currentApiKey = preferences.aiSettings.apiKeyFor(selectedProvider)
    val currentModel = preferences.aiSettings.modelFor(selectedProvider)

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onTtsNotificationChange(granted)
    }

    val sectionKeys = remember {
        listOf(
            "sec_header",
            "sec_flow",
            "sec_text",
            "sec_autoscroll",
            "sec_themes",
            "sec_colors",
            "sec_tts",
            "sec_skipped_words",
            "sec_translator",
            "sec_ai",
            "sec_library",
            "sec_cloud"
        )
    }
    val scrollToSection: (String) -> Unit = { key ->
        val targetIndex = sectionKeys.indexOf(key)
        if (targetIndex >= 0) {
            scope.launch {
                listState.animateScrollToItem(index = targetIndex, scrollOffset = 0)
                if (listState.canScrollForward &&
                    (listState.firstVisibleItemIndex != targetIndex || listState.firstVisibleItemScrollOffset != 0)
                ) {
                    listState.scrollToItem(index = targetIndex, scrollOffset = 0)
                }
            }
        }
    }

    val navBottomPad = if (!outerInsets.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    AmbientGlowBackdrop(intensity = layoutProfile.glowIntensity) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp + navBottomPad),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Item 0: Header + Quick section jump chips
            item(key = "sec_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Voltar à Biblioteca",
                                tint = theme.onSurface
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Definições",
                                style = MaterialTheme.typography.headlineMedium,
                                color = theme.onBackground
                            )
                            Text(
                                text = "Central completa de edição de texto, leitura, temas glow, biblioteca, voz TTS e nuvem",
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val sections = listOf(
                            "Fluxo & Abas" to "sec_flow",
                            "Edição de Texto" to "sec_text",
                            "Autoscroll" to "sec_autoscroll",
                            "Temas & Fontes" to "sec_themes",
                            "Cores & Misturador" to "sec_colors",
                            "Voz & Tradução" to "sec_tts",
                            "Palavras Puladas" to "sec_skipped_words",
                            "Tradutor" to "sec_translator",
                            "IA & Chaves" to "sec_ai",
                            "Biblioteca" to "sec_library",
                            "Nuvem" to "sec_cloud"
                        )
                        sections.forEach { (label, sectionKey) ->
                            AssistChip(
                                onClick = { scrollToSection(sectionKey) },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("settings_jump_$sectionKey")
                            )
                        }
                    }
                }
            }

            // Item 1: Fluxo de Leitura, Layout & Interface
            item(key = "sec_flow") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ViewStream,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Text("Fluxo de Leitura & Interface", style = MaterialTheme.typography.titleLarge)
                        }

                        Text("Modo de leitura do livro", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ReaderReadingMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = preferences.readingMode == mode,
                                    onClick = { onReadingModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ReaderReadingMode.entries.size),
                                    icon = {
                                        Icon(
                                            if (mode == ReaderReadingMode.BY_CHAPTER) Icons.Rounded.ViewDay
                                            else Icons.Rounded.ViewStream,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("settings_reading_mode_${mode.name}")
                                ) {
                                    Text(mode.labelPt, maxLines = 1)
                                }
                            }
                        }
                        Text(
                            text = preferences.readingMode.descriptionPt,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )

                        LayoutThemePickerSection(
                            selectedLayoutStyle = preferences.readerLayoutStyle,
                            selectedTabPosition = preferences.appTabPosition,
                            selectedIconPack = preferences.appIconPack,
                            selectedBrandIconStyle = preferences.appBrandIconStyle,
                            selectedPlayerStyle = preferences.playerVisualStyle,
                            onSelectLayoutStyle = onReaderLayoutStyleChange,
                            onSelectTabPosition = onAppTabPositionChange,
                            onSelectIconPack = onAppIconPackChange,
                            onSelectBrandIconStyle = onAppBrandIconStyleChange,
                            onSelectPlayerStyle = onPlayerVisualStyleChange
                        )

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))

                        SettingsSwitchRow(
                            title = "Lembrar último local ao abrir",
                            subtitle = "Reabre automaticamente a última aba ou livro onde você estava",
                            checked = preferences.rememberLastLocation,
                            onCheckedChange = onRememberLastLocationChange,
                            tag = "settings_switch_remember_last_location"
                        )

                        SettingsSwitchRow(
                            title = "Ocultar barra do leitor ao ler",
                            subtitle = "Esconde os controles superiores durante a leitura; toque no texto para exibir",
                            checked = preferences.autoHideTabsOnRead,
                            onCheckedChange = onAutoHideTabsOnReadChange,
                            tag = "settings_switch_auto_hide_tabs"
                        )

                        SettingsSwitchRow(
                            title = "Menu rápido ao tocar na palavra",
                            subtitle = "Se desligado, evita abrir cores por erro; pressionar e segurar continua selecionando",
                            checked = preferences.tapWordQuickMenuEnabled,
                            onCheckedChange = onTapWordQuickMenuChange,
                            tag = "settings_switch_tap_word_menu"
                        )

                        SettingsSwitchRow(
                            title = "Moldura ao redor da página",
                            subtitle = "Mostra ou remove o quadrado/cartão ao redor de cada capítulo",
                            checked = preferences.showPageFrame,
                            onCheckedChange = onShowPageFrameChange,
                            tag = "settings_switch_show_page_frame"
                        )

                        SettingsSwitchRow(
                            title = "Manter tela ligada enquanto lê",
                            subtitle = "Impede o dispositivo de suspender a tela enquanto o livro estiver aberto no leitor",
                            checked = preferences.keepScreenOnWhileReading,
                            onCheckedChange = onKeepScreenOnWhileReadingChange,
                            tag = "settings_switch_keep_screen_on_reading"
                        )
                    }
                }
            }

            // Item 2: Edição & Formatação Completa do Texto
            item(key = "sec_text") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.TextFields,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Column {
                                Text("Edição & Formatação do Texto", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "Justificação, tamanho, espaçamento entre linhas e letras, margens e peso",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            color = if (preferences.showPageFrame) theme.background.copy(alpha = 0.92f) else theme.background.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(if (preferences.showPageFrame) 18.dp else 12.dp),
                            border = BorderStroke(
                                width = if (preferences.showPageFrame) 1.2.dp else 0.6.dp,
                                color = if (preferences.showPageFrame) theme.glowPrimary.copy(alpha = 0.45f) else theme.outline.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val previewStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = preferences.fontOption.fontFamily,
                                fontSize = preferences.fontSizeSp.sp,
                                lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp,
                                letterSpacing = preferences.letterSpacingSp.sp,
                                fontWeight = if (preferences.isBoldText) FontWeight.Medium else FontWeight.Normal,
                                textAlign = preferences.textAlign.composeAlign
                            )
                            Column(
                                modifier = Modifier.padding(
                                    horizontal = preferences.horizontalPaddingDp.dp,
                                    vertical = 14.dp
                                )
                            ) {
                                Text(
                                    text = "Prévia (${preferences.fontOption.displayName}): \"A leitura ilumina a mente e transforma cada página em uma nova jornada.\"",
                                    style = previewStyle,
                                    color = theme.onBackground
                                )
                                Spacer(modifier = Modifier.height(preferences.paragraphSpacingDp.dp))
                                Text(
                                    text = "Segundo parágrafo para visualizar exatamente o espaço entre parágrafos e a justificação.",
                                    style = previewStyle,
                                    color = theme.onBackground.copy(alpha = 0.88f)
                                )
                            }
                        }

                        Text("Alinhamento", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ReaderTextAlign.entries.forEachIndexed { idx, alignOpt ->
                                val icon = when (alignOpt) {
                                    ReaderTextAlign.START -> Icons.AutoMirrored.Rounded.FormatAlignLeft
                                    ReaderTextAlign.JUSTIFY -> Icons.Rounded.FormatAlignJustify
                                    ReaderTextAlign.CENTER -> Icons.Rounded.FormatAlignCenter
                                }
                                SegmentedButton(
                                    selected = preferences.textAlign == alignOpt,
                                    onClick = { onTextAlignChange(alignOpt) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ReaderTextAlign.entries.size),
                                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("settings_align_${alignOpt.name}")
                                ) {
                                    Text(alignOpt.labelPt, maxLines = 1)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tamanho do texto: ${preferences.fontSizeSp.safeRoundToInt(18)} sp",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onFontSizeChange((preferences.fontSizeSp - 1f).coerceAtLeast(13f)) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Diminuir fonte", modifier = Modifier.size(16.dp))
                                }
                                OutlinedButton(
                                    onClick = { onFontSizeChange((preferences.fontSizeSp + 1f).coerceAtMost(30f)) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Aumentar fonte", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Slider(
                            value = preferences.fontSizeSp,
                            onValueChange = onFontSizeChange,
                            valueRange = 13f..30f
                        )

                        Text(
                            text = "Espaçamento entre linhas: ${String.format("%.2fx", preferences.lineHeightMultiplier)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.lineHeightMultiplier,
                            onValueChange = onLineHeightChange,
                            valueRange = 1.2f..2.2f
                        )

                        Text(
                            text = "Espaçamento entre letras: ${String.format("%.1f sp", preferences.letterSpacingSp)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.letterSpacingSp,
                            onValueChange = onLetterSpacingChange,
                            valueRange = -0.5f..2.5f
                        )

                        Text(
                            text = "Espaçamento entre parágrafos: ${preferences.paragraphSpacingDp.safeRoundToInt(14)} dp",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.paragraphSpacingDp,
                            onValueChange = onParagraphSpacingChange,
                            valueRange = 2f..48f,
                            modifier = Modifier.testTag("settings_slider_paragraph_spacing")
                        )

                        Text(
                            text = "Margens laterais: ${preferences.horizontalPaddingDp.safeRoundToInt(22)} dp",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.horizontalPaddingDp,
                            onValueChange = onHorizontalPaddingChange,
                            valueRange = 12f..44f
                        )

                        SettingsSwitchRow(
                            title = "Peso mais firme (Seminegrito)",
                            subtitle = "Melhora o contraste das letras em leituras prolongadas",
                            checked = preferences.isBoldText,
                            onCheckedChange = onBoldTextChange,
                            tag = "settings_switch_bold_text"
                        )
                    }
                }
            }

            // Item 3: Rolagem Automática (Autoscroll)
            item(key = "sec_autoscroll") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardDoubleArrowDown,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Column {
                                Text("Rolagem Automática (Autoscroll)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Defina o ritmo padrão do autoscroll no leitor",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = "Velocidade do Autoscroll: ${String.format("%.1fx", preferences.autoScrollSpeed)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.autoScrollSpeed,
                            onValueChange = onAutoScrollSpeedChange,
                            valueRange = 0.4f..3.0f
                        )
                    }
                }
            }

            // Item 4: Temas, Cores Glow & Fontes
            item(key = "sec_themes") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Text("Temas, Fontes & Escala Global", style = MaterialTheme.typography.titleLarge)
                        }

                        Text("Temas do App (${ReaderThemeMode.entries.size} paletas)", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ReaderThemeMode.entries.forEach { mode ->
                                val isSelected = preferences.themeMode == mode
                                val dyn = if (mode.isBookCoverDynamic) {
                                    deriveBookCoverPalette(mode, activeBookCoverHex)
                                } else null
                                val cardBg = dyn?.background ?: mode.background
                                val cardGlow = dyn?.glowPrimary ?: mode.glowPrimary
                                val cardOutline = dyn?.outline ?: mode.outline
                                val cardOnBg = dyn?.onBackground ?: mode.onBackground
                                val cardOnVar = dyn?.onSurfaceVariant ?: mode.onSurfaceVariant
                                Surface(
                                    color = cardBg,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .width(148.dp)
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) cardGlow else cardOutline,
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSelectTheme(mode) }
                                        .testTag("theme_card_${mode.name}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(cardGlow)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = "Selecionado",
                                                    tint = cardGlow,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = mode.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = cardOnBg
                                        )
                                        Text(
                                            text = mode.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cardOnVar,
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }

                        Text("Cor de destaque e brilho (Glow)", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AccentColorOption.entries.forEach { accent ->
                                val sel = preferences.accentColor == accent
                                val swatch = when (accent) {
                                    AccentColorOption.BOOK_COVER -> deriveBookCoverAccents(activeBookCoverHex, theme.isDark).first
                                    AccentColorOption.THEME_DEFAULT -> if (preferences.themeMode.isBookCoverDynamic) {
                                        deriveBookCoverAccents(activeBookCoverHex, preferences.themeMode.isDark).first
                                    } else {
                                        preferences.themeMode.primary
                                    }
                                    else -> accent.primaryOverride ?: preferences.themeMode.primary
                                }
                                FilterChip(
                                    selected = sel,
                                    onClick = { onSelectAccentColor(accent) },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                        )
                                    },
                                    label = { Text(accent.displayName) }
                                )
                            }
                        }

                        Text(
                            text = "Fonte do Texto do Leitor (${ReaderFontOption.entries.size} fontes • somente livro)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ReaderFontOption.entries.forEach { fontOpt ->
                                val isSelected = preferences.fontOption == fontOpt
                                Surface(
                                    color = if (isSelected) theme.primaryContainer else theme.background,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) theme.primary else theme.outline.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSelectFont(fontOpt) }
                                        .testTag("font_card_${fontOpt.name}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Aa Bb Cc",
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontFamily = fontOpt.fontFamily
                                            ),
                                            color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                        )
                                        Text(
                                            text = fontOpt.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                        )
                                        Text(
                                            text = fontOpt.styleTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.22f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.FormatSize,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                )
                                Column {
                                    Text(
                                        text = "Fonte, Letras & Ícones do App (Global)",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Altera menus, botões e biblioteca sem mexer no texto do livro",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                            }
                            if (preferences.uiFontOption != UiFontOption.SYSTEM_DEFAULT ||
                                preferences.uiFontScale != 1.0f ||
                                preferences.uiIconScale != 1.0f
                            ) {
                                AssistChip(
                                    onClick = {
                                        onUiFontOptionChange(UiFontOption.SYSTEM_DEFAULT)
                                        onUiFontScaleChange(1.0f)
                                        onUiIconScaleChange(1.0f)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("100%") }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            UiFontOption.entries.forEach { uiFont ->
                                val isSelected = preferences.uiFontOption == uiFont
                                Surface(
                                    color = if (isSelected) theme.primaryContainer else theme.background,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) theme.primary else theme.outline.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .width(154.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onUiFontOptionChange(uiFont) }
                                        .testTag("ui_font_card_${uiFont.name}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Aa Bb • Botão",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = uiFont.fontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (isSelected) theme.onPrimaryContainer else theme.onSurface,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = uiFont.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                        )
                                        Text(
                                            text = uiFont.styleTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Tamanho das letras do App: ${(preferences.uiFontScale * 100).safeRoundToInt(100)}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.uiFontScale,
                            onValueChange = onUiFontScaleChange,
                            valueRange = 0.80f..1.40f,
                            modifier = Modifier.testTag("settings_slider_ui_font_scale")
                        )

                        Text(
                            text = "Tamanho dos ícones do App: ${(preferences.uiIconScale * 100).safeRoundToInt(100)}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = preferences.uiIconScale,
                            onValueChange = onUiIconScaleChange,
                            valueRange = 0.75f..1.45f,
                            modifier = Modifier.testTag("settings_slider_ui_icon_scale")
                        )
                    }
                }
            }

            // Item 5: Cores Vivas, Estilos de Sublinhado & Misturador de Cores
            item(key = "sec_colors") {
                HighlightColorAndMixerCard(
                    defaultStyle = preferences.defaultHighlightStyle,
                    highlightOpacity = preferences.highlightOpacity,
                    customColors = preferences.customHighlightColors,
                    onDefaultStyleChange = onDefaultHighlightStyleChange,
                    onHighlightOpacityChange = onHighlightOpacityChange,
                    onAddCustomColor = onAddCustomHighlightColor,
                    onRemoveCustomColor = onRemoveCustomHighlightColor
                )
            }

            // Item 6: Narração, Tradução & Gerenciador TTS
            item(key = "sec_tts") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier.testTag("tts_manager_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Column {
                                Text("Narração, Tradução & TTS", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Escolha motor Nativo ou Rust Native e vozes de narração e diálogo",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }

                        Text("O que o leitor deve narrar em voz alta:", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AudioNarrationMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = preferences.audioNarrationMode == mode,
                                    onClick = { onAudioNarrationModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AudioNarrationMode.entries.size)
                                ) {
                                    Text(mode.shortLabel, maxLines = 1)
                                }
                            }
                        }

                        Text("Idioma de tradução (${preferences.translationTargetLang}):", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            languages.forEach { lang ->
                                FilterChip(
                                    selected = preferences.translationTargetLang == lang,
                                    onClick = { onTranslationLangChange(lang) },
                                    label = { Text(lang) }
                                )
                            }
                        }

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        Text("Fonte de voz TTS", style = MaterialTheme.typography.labelLarge)
                        val isNeuralMode = preferences.ttsNeuralOfflineEnabled
                        val isSystemTts = !isNeuralMode && !preferences.ttsUseMicrosoftOnline
                        val isMicrosoftSync = !isNeuralMode && preferences.ttsUseMicrosoftOnline && preferences.ttsOnlineBackend == "MICROSOFT"
                        val isRustNative = !isNeuralMode && preferences.ttsUseMicrosoftOnline && preferences.ttsOnlineBackend != "MICROSOFT"
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = isSystemTts,
                                onClick = { onTtsUseMicrosoftOnlineChange(false) },
                                shape = SegmentedButtonDefaults.itemShape(0, 4),
                                modifier = Modifier.testTag("tts_source_android")
                            ) {
                                Text("Sistema", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            SegmentedButton(
                                selected = isNeuralMode,
                                onClick = { onTtsNeuralOfflineChange(true) },
                                shape = SegmentedButtonDefaults.itemShape(1, 4),
                                modifier = Modifier.testTag("tts_source_neural")
                            ) {
                                Text("Neural", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            SegmentedButton(
                                selected = isRustNative,
                                onClick = { onTtsOnlineBackendChange("RUST") },
                                shape = SegmentedButtonDefaults.itemShape(2, 4),
                                modifier = Modifier.testTag("tts_source_rust")
                            ) {
                                Text("Rust", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            SegmentedButton(
                                selected = isMicrosoftSync,
                                onClick = { onTtsOnlineBackendChange("MICROSOFT") },
                                shape = SegmentedButtonDefaults.itemShape(3, 4),
                                modifier = Modifier.testTag("tts_source_microsoft")
                            ) {
                                Text("MS Sync", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (isNeuralMode) {
                            NeuralOfflineVoicesSection(
                                preferences = preferences,
                                actions = neuralVoiceActions,
                                dialogueSwitchBlock = {
                                    SettingsSwitchRow(
                                        title = "Voz separada para Diálogos",
                                        subtitle = "Alterna automaticamente para outra voz neural nas falas entre aspas ou travessão",
                                        checked = preferences.ttsDialogueVoiceEnabled,
                                        onCheckedChange = onTtsDialogueVoiceEnabledChange,
                                        tag = "settings_switch_neural_dialogue_voice"
                                    )
                                }
                            )
                        } else if (preferences.ttsUseMicrosoftOnline) {
                            val nativeAvailable = runCatching {
                                EdgeTtsNative.canUseNativeNonBlocking()
                            }.getOrDefault(false)
                            val backendHealthy = isMicrosoftSync || nativeAvailable

                            val selectedNarrationMs = audioState.availableMsVoices.firstOrNull {
                                it.shortName == preferences.msNarrationVoiceShortName
                            }
                            val selectedDialogueMs = audioState.availableMsVoices.firstOrNull {
                                it.shortName == preferences.msDialogueVoiceShortName
                            }

                            Surface(
                                color = if (backendHealthy) theme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = when {
                                        isMicrosoftSync -> "Motor Microsoft Sync ativo (WordBoundary exato palavra por palavra)"
                                        nativeAvailable -> "Motor Rust Native ativo (PCM 48 kHz + Sync Acústico/WordBoundary)"
                                        else -> "Rust indisponível — usando Microsoft Sync direto"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (backendHealthy) theme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            if (!audioState.statusMessage.isNullOrBlank()) {
                                Text(
                                    text = audioState.statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(18.dp))
                                    )
                                    Text(
                                        text = "Catálogo Rust Native (${audioState.availableMsVoices.size} vozes • Todos os idiomas)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = theme.primary
                                    )
                                }
                                IconButton(
                                    onClick = onRefreshMsVoices,
                                    enabled = !audioState.isMsVoicesLoading
                                ) {
                                    if (audioState.isMsVoicesLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            contentDescription = "Atualizar catálogo Rust Native",
                                            tint = theme.primary,
                                            modifier = Modifier.size(scaledIconSize(18.dp))
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = theme.background.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, theme.glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Voz de Narração (Rust Native)", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = selectedNarrationMs?.let {
                                            "${it.displayName} (${it.gender}) • ${it.languageLabelPt}"
                                        } ?: preferences.msNarrationVoiceShortName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = theme.onSurface
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { showMsNarrationPicker = true },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ms_narration_voice_picker_btn")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Tune,
                                                contentDescription = null,
                                                modifier = Modifier.size(scaledIconSize(16.dp))
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Escolher Voz...", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = { onPreviewVoice(false) },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(scaledIconSize(16.dp))
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Testar")
                                        }
                                    }
                                }
                            }

                            SettingsSwitchRow(
                                title = "Voz separada para Diálogos",
                                subtitle = "Alterna automaticamente para uma 2ª voz nas falas entre aspas ou travessão",
                                checked = preferences.ttsDialogueVoiceEnabled,
                                onCheckedChange = onTtsDialogueVoiceEnabledChange,
                                tag = "settings_switch_tts_dialogue_voice"
                            )

                            if (preferences.ttsDialogueVoiceEnabled) {
                                Surface(
                                    color = theme.background.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Forum,
                                                contentDescription = null,
                                                tint = theme.primary,
                                                modifier = Modifier.size(scaledIconSize(18.dp))
                                            )
                                            Text("Voz de Diálogo (Rust Native)", style = MaterialTheme.typography.labelLarge)
                                        }
                                        Text(
                                            text = selectedDialogueMs?.let {
                                                "${it.displayName} (${it.gender}) • ${it.languageLabelPt}"
                                            } ?: preferences.msDialogueVoiceShortName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = theme.onSurface
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { showMsDialoguePicker = true },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("ms_dialogue_voice_picker_btn")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Tune,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(scaledIconSize(16.dp))
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Escolher Voz...", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = { onPreviewVoice(true) },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(scaledIconSize(16.dp))
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Testar")
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (audioState.availableEngines.isEmpty()) {
                                Text(
                                    text = "Motor ativo: ${audioState.activeEngineLabel}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            } else {
                                audioState.availableEngines.forEach { engine ->
                                    val selected = engine.packageName == audioState.activeEnginePackage
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onSwitchTtsEngine(engine.packageName) }
                                            .padding(vertical = 8.dp, horizontal = 4.dp)
                                            .testTag("tts_engine_${engine.packageName}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = { onSwitchTtsEngine(engine.packageName) }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = engine.label,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                text = if (engine.isSystemDefault) "Motor Nativo do Sistema (${engine.packageName})"
                                                else "Motor Externo (${engine.packageName})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = theme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (!audioState.statusMessage.isNullOrBlank()) {
                                Text(
                                    text = audioState.statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            if (audioState.availableVoices.isNotEmpty()) {
                                val currentNarrationAndroid = audioState.availableVoices.firstOrNull {
                                    it.name == (preferences.ttsVoiceName ?: audioState.activeVoiceName)
                                }
                                Surface(
                                    color = theme.background.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, theme.glassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Voz de Narração (Android)", style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            text = currentNarrationAndroid?.let {
                                                "${it.localeLabel} • ${it.name}"
                                            } ?: (audioState.activeVoiceName ?: "Padrão do sistema"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = theme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { showAndroidNarrationPicker = true },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("android_narration_voice_picker_btn")
                                            ) {
                                                Text("Escolher Voz (${audioState.availableVoices.size})", maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = { onPreviewVoice(false) },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Testar")
                                            }
                                        }
                                    }
                                }

                                SettingsSwitchRow(
                                    title = "Voz separada para Diálogos",
                                    subtitle = "Usa uma 2ª voz diferente para falas entre aspas ou travessão",
                                    checked = preferences.ttsDialogueVoiceEnabled,
                                    onCheckedChange = onTtsDialogueVoiceEnabledChange,
                                    tag = "settings_switch_android_dialogue_voice"
                                )

                                if (preferences.ttsDialogueVoiceEnabled) {
                                    val currentDialogueAndroid = audioState.availableVoices.firstOrNull {
                                        it.name == preferences.androidDialogueVoiceName
                                    }
                                    Surface(
                                        color = theme.background.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text("Voz de Diálogo (Android)", style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = currentDialogueAndroid?.let {
                                                    "${it.localeLabel} • ${it.name}"
                                                } ?: "Selecione uma voz secundária para diálogos",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = theme.onSurfaceVariant
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = { showAndroidDialoguePicker = true },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("android_dialogue_voice_picker_btn")
                                                ) {
                                                    Text("Escolher Voz...", maxLines = 1)
                                                }
                                                OutlinedButton(
                                                    onClick = { onPreviewVoice(true) },
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Testar")
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Surface(
                                    color = theme.background.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, theme.glassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Motor Ativo", style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = "${audioState.activeEngineLabel} • Voz padrão do aplicativo externo",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = theme.onSurfaceVariant
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { onPreviewVoice(false) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("android_test_active_engine_btn")
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Testar")
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(20.dp))
                            )
                            Text(
                                text = "Velocidade da narração: ${String.format("%.2fx", preferences.ttsSpeechRate)}",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Slider(
                            value = preferences.ttsSpeechRate,
                            onValueChange = onSpeechRateChange,
                            valueRange = 0.6f..2.2f
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(20.dp))
                            )
                            Text(
                                text = "Tom da voz (Pitch): ${String.format("%.2fx", preferences.ttsPitch)}",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Slider(
                            value = preferences.ttsPitch,
                            onValueChange = onPitchChange,
                            valueRange = 0.7f..1.5f
                        )

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        Text("Qualidade da voz (${preferences.ttsVoiceQuality.labelPt})", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val qualities = TtsVoiceQuality.entries
                            qualities.forEachIndexed { idx, quality ->
                                SegmentedButton(
                                    selected = preferences.ttsVoiceQuality == quality,
                                    onClick = { onTtsVoiceQualityChange(quality) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, qualities.size),
                                    modifier = Modifier.testTag("settings_tts_quality_${quality.name}")
                                ) {
                                    Text(quality.labelPt, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Text(
                            text = preferences.ttsVoiceQuality.descriptionPt,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )

                        Text("Expressividade (${preferences.ttsExpressiveness.labelPt})", style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val levels = TtsExpressiveness.entries
                            levels.forEachIndexed { idx, expr ->
                                SegmentedButton(
                                    selected = preferences.ttsExpressiveness == expr,
                                    onClick = { onTtsExpressivenessChange(expr) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, levels.size),
                                    modifier = Modifier.testTag("settings_tts_expressiveness_${expr.name}")
                                ) {
                                    Text(expr.labelPt, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Pausa entre frases: ${preferences.ttsSentencePauseMs} ms",
                                style = MaterialTheme.typography.labelLarge
                            )
                            TextButton(
                                onClick = { onTtsSentencePauseMsChange(160) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_tts_pause_reset_btn")
                            ) {
                                Text("Padrão")
                            }
                        }
                        Slider(
                            value = preferences.ttsSentencePauseMs.coerceIn(50, 800).toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 10f).roundToInt() * 10).coerceIn(50, 800)
                                onTtsSentencePauseMsChange(snapped)
                            },
                            valueRange = 50f..800f,
                            modifier = Modifier.testTag("settings_tts_pause_slider")
                        )

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            title = "Pré-gerar capítulos ao narrar",
                            subtitle = "Continua gerando as próximas frases e páginas em segundo plano com progresso na notificação",
                            checked = preferences.ttsPreloadChapters,
                            onCheckedChange = onTtsPreloadChaptersChange,
                            tag = "settings_switch_tts_preload"
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Fluxos simultâneos (threads)",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (preferences.ttsPreloadChapters) theme.onSurface else theme.onSurfaceVariant
                            )
                            val threadOptions = listOf(0 to "Auto", 1 to "1", 2 to "2", 4 to "4")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                threadOptions.forEach { (value, label) ->
                                    FilterChip(
                                        selected = preferences.ttsPrefetchThreads == value,
                                        enabled = preferences.ttsPreloadChapters,
                                        onClick = { onTtsPrefetchThreadsChange(value) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_tts_threads_$value")
                                    )
                                }
                            }
                            Text(
                                text = "Online usa até 4 fluxos com decodificação paralela; apps externos usam até 2 filas isoladas; vozes neurais offline otimizam automaticamente por motor.",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            title = "Ativar Modo Foco automaticamente (TTS)",
                            subtitle = "Após inatividade enquanto o livro é narrado, mantém o ecrã ligado com frases grandes e palavras destacadas",
                            checked = preferences.ttsFocusLockAutoEnabled,
                            onCheckedChange = onTtsFocusLockAutoEnabledChange,
                            tag = "settings_switch_tts_focus_lock_auto"
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Tempo de espera para o Modo Foco",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (preferences.ttsFocusLockAutoEnabled) theme.onSurface else theme.onSurfaceVariant
                            )
                            val timeoutOptions = listOf(10 to "10s", 15 to "15s", 30 to "30s", 60 to "60s")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                timeoutOptions.forEach { (sec, label) ->
                                    FilterChip(
                                        selected = preferences.ttsFocusLockTimeoutSec == sec,
                                        enabled = preferences.ttsFocusLockAutoEnabled,
                                        onClick = { onTtsFocusLockTimeoutSecChange(sec) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_tts_focus_timeout_$sec")
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Fundo escuro OLED e brilho reduzido",
                            subtitle = "Escurece a tela no Modo Foco para poupar bateria e não incomodar à noite",
                            checked = preferences.ttsFocusLockDimScreen,
                            onCheckedChange = onTtsFocusLockDimScreenChange,
                            tag = "settings_switch_tts_focus_lock_dim"
                        )

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            title = "Narrar imagens, tabelas e figuras no TTS",
                            subtitle = "Lê descrições visuais, legendas e linhas de tabelas em voz alta",
                            checked = preferences.ttsReadFiguresAndTables,
                            onCheckedChange = onTtsReadFiguresAndTablesChange,
                            tag = "settings_switch_tts_figures_tables"
                        )

                        SettingsSwitchRow(
                            title = "Notificação de leitura em voz alta no telefone",
                            subtitle = "Exibe controles de reproduzir/pausar e capítulo atual na barra de notificações",
                            checked = preferences.ttsNotificationEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onTtsNotificationChange(enabled)
                                }
                            },
                            tag = "settings_switch_tts_notification"
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showPronunciationDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_pronunciation_editor_btn")
                            ) {
                                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pronúncia (${preferences.pronunciationRules.size})", maxLines = 1)
                            }
                            val timerLabel = when {
                                !sleepTimerState.isActive -> "Temporizador"
                                sleepTimerState.mode == SleepTimerMode.MINUTES ->
                                    "${sleepTimerState.remainingSeconds / 60}m"
                                else -> "${sleepTimerState.remainingChapters} cap."
                            }
                            OutlinedButton(
                                onClick = { showSleepTimerSheet = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_sleep_timer_btn")
                            ) {
                                Icon(
                                    if (sleepTimerState.isActive) Icons.Rounded.Timer else Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(timerLabel, maxLines = 1)
                            }
                        }
                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Áudios offline com destaque",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = OfflineAudioMetadataStore.formatBytesLabel(totalOfflineAudioBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = theme.primary
                                )
                            }
                            Text(
                                text = "Manter baixados por:",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OfflineAudioMetadataStore.retentionDayOptions.forEach { (days, label) ->
                                    FilterChip(
                                        selected = preferences.offlineAudioRetentionDays == days,
                                        onClick = { onOfflineAudioRetentionDaysChange(days) },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier.testTag("settings_offline_retention_$days")
                                    )
                                }
                            }
                            SettingsSwitchRow(
                                title = "Usar voz atual se diferente da baixada",
                                subtitle = "Ativo: narra ao vivo com a voz selecionada. Desativado: reproduz sempre o áudio offline salvo.",
                                checked = preferences.preferLiveVoiceOnMismatch,
                                onCheckedChange = onPreferLiveVoiceOnMismatchChange,
                                tag = "settings_switch_prefer_live_voice"
                            )
                            OutlinedButton(
                                onClick = { showConfirmClearOfflineAudio = true },
                                enabled = totalOfflineAudioBytes > 0L,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_clear_all_offline_audio_btn")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Limpar todos os áudios offline", maxLines = 1)
                            }
                        }
                    }
                }
            }
            // Item 7: Skipped TTS Words card
            item(key = "sec_skipped_words") {
                var newSkippedWord by remember { mutableStateOf("") }
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier.testTag("settings_skipped_words_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Palavras puladas na narração (${preferences.skippedTtsWords.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                            if (preferences.skippedTtsWords.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearSkippedTtsWords,
                                    modifier = Modifier.testTag("settings_clear_skipped_words_btn")
                                ) {
                                    Text("Limpar")
                                }
                            }
                        }
                        Text(
                            text = "Palavras ou siglas listadas aqui serão ignoradas pelo sintetizador sem quebrar o destaque do restante da frase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = newSkippedWord,
                                onValueChange = { newSkippedWord = it },
                                label = { Text("Ex.: i.e., Fig., pág.") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_skipped_word_input")
                            )
                            Button(
                                onClick = {
                                    val clean = newSkippedWord.trim()
                                    if (clean.isNotEmpty()) {
                                        onAddSkippedTtsWord(clean)
                                        newSkippedWord = ""
                                    }
                                },
                                enabled = newSkippedWord.isNotBlank(),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_add_skipped_word_btn")
                            ) {
                                Text("Adicionar")
                            }
                        }
                        if (preferences.skippedTtsWords.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                preferences.skippedTtsWords.forEach { word ->
                                    AssistChip(
                                        onClick = { onRemoveSkippedTtsWord(word) },
                                        label = { Text(word, maxLines = 1) },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remover $word",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("settings_skipped_chip_${word.lowercase().replace(" ", "_")}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Item 8: Standalone Translator card (separate from AI)
            item(key = "sec_translator") {
                val translatorEngines = listOf(
                    "AUTO" to "Auto",
                    "GOOGLE_WEB" to "Google",
                    "MYMEMORY" to "MyMemory",
                    "LIBRETRANSLATE" to "LibreTranslate",
                    "AI" to "IA"
                )
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier.testTag("settings_translator_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Tradutor",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = "Configure o tradutor separado da IA para capítulos inteiros e para palavras selecionadas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                        Text(
                            text = "Idioma de destino padrão",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            languages.forEach { lang ->
                                FilterChip(
                                    selected = preferences.translationTargetLang == lang,
                                    onClick = { onTranslationLangChange(lang) },
                                    label = { Text(lang, maxLines = 1) },
                                    modifier = Modifier.testTag("settings_trans_lang_$lang")
                                )
                            }
                        }
                        Text(
                            text = "Tradutor para capítulos / texto",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            translatorEngines.forEach { (id, label) ->
                                FilterChip(
                                    selected = preferences.preferredTranslatorEngine == id,
                                    onClick = { onPreferredTranslatorEngineChange(id) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("settings_text_translator_$id")
                                )
                            }
                        }
                        Text(
                            text = "Tradutor para palavras selecionadas",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            translatorEngines.forEach { (id, label) ->
                                FilterChip(
                                    selected = preferences.preferredWordTranslatorEngine == id,
                                    onClick = { onPreferredWordTranslatorEngineChange(id) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("settings_word_translator_$id")
                                )
                            }
                        }
                        Text(
                            text = "Exibição traduzida no leitor",
                            style = MaterialTheme.typography.labelLarge
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            TranslationDisplayMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = preferences.translationDisplayMode == mode,
                                    onClick = { onTranslationDisplayModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        idx,
                                        TranslationDisplayMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("settings_translation_display_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.shortLabel, maxLines = 1)
                                }
                            }
                        }
                        val resolvedSettingsTransActions = remember(translationVoiceActions, onBilingualAutoVoiceChange) {
                            if (translationVoiceActions == com.example.ui.sheets.TranslationVoiceActions()) {
                                translationVoiceActions.copy(onAutoVoiceChange = onBilingualAutoVoiceChange)
                            } else {
                                translationVoiceActions
                            }
                        }
                        com.example.ui.sheets.TranslationVoiceSelectorSection(
                            preferences = preferences,
                            audioState = audioState,
                            actions = resolvedSettingsTransActions,
                            tagPrefix = "settings_translation_voice"
                        )
                    }
                }
            }

            // Item 9: Inteligência Artificial (Escolha do Usuário: OpenRouter, OpenAI, Claude, Groq, Gemini)
            item(key = "sec_ai") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier.testTag("ai_settings_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Column {
                                Text("Inteligência Artificial & Chaves API", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Nenhuma IA é forçada como padrão — escolha OpenRouter, OpenAI, Claude, Groq, Gemini ou servidor compatível",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }

                        Text("Provedor de IA escolhido", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiProviderOption.entries.forEach { provider ->
                                FilterChip(
                                    selected = selectedProvider == provider,
                                    onClick = { onAiProviderChange(provider) },
                                    label = { Text(provider.shortLabel, maxLines = 1) },
                                    modifier = Modifier.testTag("ai_provider_${provider.name}")
                                )
                            }
                        }

                        Text(
                            text = selectedProvider.labelPt,
                            style = MaterialTheme.typography.titleSmall,
                            color = theme.primary
                        )

                        if (selectedProvider == AiProviderOption.NONE) {
                            Surface(
                                color = theme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, theme.glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Você está no controle: nenhuma IA vem ativada por padrão. Escolha acima OpenRouter (multi-modelos com 1 chave), OpenAI, Claude, Groq, Gemini ou servidor próprio para ativar análises, tradução e organização por IA.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            if (selectedProvider == AiProviderOption.GEMINI_API) {
                                val savedKeys = preferences.aiSettings.resolvedGeminiKeys()
                                val activeKeyId = preferences.aiSettings.activeGeminiEntry()?.id
                                var newKeyLabel by remember { mutableStateOf("") }
                                var newKeyValue by remember { mutableStateOf("") }

                                Surface(
                                    color = theme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, theme.glassBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("gemini_multi_key_section")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Chaves API do Gemini (${savedKeys.size})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = "Salve múltiplas chaves (ex.: Chave Principal, Chave Reserva). Se uma atingir a cota diária (Erro 429), o app troca automaticamente para a próxima e repete o pedido.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = theme.onSurfaceVariant
                                        )

                                        if (savedKeys.isNotEmpty()) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                savedKeys.forEach { entry ->
                                                    val isActive = entry.id == activeKeyId
                                                    Surface(
                                                        color = if (isActive) {
                                                            theme.primaryContainer.copy(alpha = 0.7f)
                                                        } else {
                                                            theme.background.copy(alpha = 0.6f)
                                                        },
                                                        shape = RoundedCornerShape(12.dp),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isActive) theme.primary else theme.outline.copy(alpha = 0.25f)
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            RadioButton(
                                                                selected = isActive,
                                                                onClick = { onSelectActiveGeminiApiKey(entry.id) },
                                                                modifier = Modifier.testTag("gemini_key_radio_${entry.id}")
                                                            )
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = entry.label,
                                                                    style = MaterialTheme.typography.labelLarge,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                                Text(
                                                                    text = if (isActive) {
                                                                        "${entry.maskedKey()} • Ativa agora"
                                                                    } else {
                                                                        "${entry.maskedKey()} • Reserva"
                                                                    },
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = if (isActive) theme.primary else theme.onSurfaceVariant
                                                                )
                                                            }
                                                            if (!isActive) {
                                                                TextButton(
                                                                    onClick = { onSelectActiveGeminiApiKey(entry.id) },
                                                                    modifier = Modifier
                                                                        .heightIn(min = 48.dp)
                                                                        .testTag("gemini_key_select_${entry.id}")
                                                                ) {
                                                                    Text("Usar")
                                                                }
                                                            }
                                                            IconButton(
                                                                onClick = { onRemoveGeminiApiKey(entry.id) },
                                                                modifier = Modifier.testTag("gemini_key_delete_${entry.id}")
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                                    contentDescription = "Remover ${entry.label}",
                                                                    tint = theme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        OutlinedTextField(
                                            value = newKeyLabel,
                                            onValueChange = { newKeyLabel = it },
                                            label = { Text("Nome da chave (ex.: Chave Principal, Chave Reserva)") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("gemini_key_label_input")
                                        )
                                        OutlinedTextField(
                                            value = newKeyValue,
                                            onValueChange = { newKeyValue = it },
                                            label = { Text("Nova chave API (${selectedProvider.keyHint})") },
                                            placeholder = { Text(selectedProvider.keyHint) },
                                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                            trailingIcon = {
                                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                                    Icon(
                                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                        contentDescription = if (showApiKey) "Ocultar chave" else "Mostrar chave"
                                                    )
                                                }
                                            },
                                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("ai_api_key_input")
                                        )
                                        Button(
                                            onClick = {
                                                val cleanKey = newKeyValue.trim()
                                                if (cleanKey.isNotEmpty()) {
                                                    onAddGeminiApiKey(newKeyLabel.trim(), cleanKey)
                                                    newKeyLabel = ""
                                                    newKeyValue = ""
                                                }
                                            },
                                            enabled = newKeyValue.isNotBlank(),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("gemini_add_key_btn")
                                        ) {
                                            Text("Adicionar chave Gemini à lista")
                                        }
                                    }
                                }
                            } else if (selectedProvider.requiresApiKey || selectedProvider == AiProviderOption.CUSTOM_OPENAI) {
                                OutlinedTextField(
                                    value = currentApiKey,
                                    onValueChange = { onAiApiKeyChange(selectedProvider, it) },
                                    label = {
                                        Text(
                                            when {
                                                selectedProvider == AiProviderOption.OPENROUTER ->
                                                    "Chave API OpenRouter (sk-or-...) — vale para TODOS os modelos"
                                                selectedProvider.requiresApiKey ->
                                                    "Chave API (${selectedProvider.keyHint})"
                                                else ->
                                                    "Chave API (opcional)"
                                            }
                                        )
                                    },
                                    placeholder = { Text(selectedProvider.keyHint) },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { showApiKey = !showApiKey }) {
                                            Icon(
                                                imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (showApiKey) "Ocultar chave" else "Mostrar chave"
                                            )
                                        }
                                    },
                                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_api_key_input")
                                )
                            }

                            OutlinedTextField(
                                value = currentModel,
                                onValueChange = { onAiModelChange(selectedProvider, it) },
                                label = { Text("Modelo (padrão: ${selectedProvider.defaultModel})") },
                                placeholder = { Text(selectedProvider.defaultModel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_model_input")
                            )

                            if (selectedProvider == AiProviderOption.GEMINI_API || selectedProvider == AiProviderOption.FIREBASE_GEMINI) {
                                Text(
                                    text = "Escolha o modelo oficial do Google Gemini ou digite qualquer identificador personalizado:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                                val geminiPresets = listOf(
                                    "gemini-3.5-flash-lite" to "Gemini 3.5 Lite",
                                    "gemini-helium" to "Gemini Helium",
                                    "gemini-3.8-flash-lite" to "Gemini 3.8 Lite",
                                    "gemini-3.8-flash" to "Gemini 3.8 Flash",
                                    "gemini-3.6-flash" to "Gemini 3.6 Flash"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    geminiPresets.forEach { (modelId, chipLabel) ->
                                        FilterChip(
                                            selected = currentModel.equals(modelId, ignoreCase = true),
                                            onClick = { onAiModelChange(selectedProvider, modelId) },
                                            label = { Text(chipLabel, maxLines = 1) },
                                            modifier = Modifier.testTag("gemini_preset_${chipLabel.replace(" ", "_")}")
                                        )
                                    }
                                }
                            }

                            if (selectedProvider == AiProviderOption.OPENROUTER) {
                                Text(
                                    text = "No OpenRouter você usa apenas UMA chave própria da OpenRouter (sk-or-...) para acessar modelos da OpenAI, Anthropic, DeepSeek, Meta Llama, Qwen, Google e vários outros — não precisa de chave separada de nenhum provedor.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                                val openRouterPresets = listOf(
                                    "openrouter/auto" to "Auto (Multi-IA)",
                                    "openai/gpt-4o-mini" to "GPT-4o mini",
                                    "anthropic/claude-3.5-sonnet" to "Claude 3.5",
                                    "deepseek/deepseek-chat" to "DeepSeek V3",
                                    "meta-llama/llama-3.3-70b-instruct" to "Llama 3.3",
                                    "qwen/qwen-2.5-72b-instruct" to "Qwen 2.5",
                                    "google/gemini-3.5-flash-lite" to "Gemini 3.5"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    openRouterPresets.forEach { (modelId, chipLabel) ->
                                        FilterChip(
                                            selected = currentModel.equals(modelId, ignoreCase = true),
                                            onClick = { onAiModelChange(AiProviderOption.OPENROUTER, modelId) },
                                            label = { Text(chipLabel, maxLines = 1) },
                                            modifier = Modifier.testTag("openrouter_preset_${chipLabel.replace(" ", "_")}")
                                        )
                                    }
                                }
                            }

                            if (selectedProvider == AiProviderOption.CUSTOM_OPENAI) {
                                OutlinedTextField(
                                    value = preferences.aiSettings.customBaseUrl,
                                    onValueChange = onAiCustomBaseUrlChange,
                                    label = { Text("URL Base do Servidor (ex.: https://api.openai.com/v1)") },
                                    placeholder = { Text(selectedProvider.defaultBaseUrl) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_custom_url_input")
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onTestAiConnection,
                            enabled = selectedProvider != AiProviderOption.NONE && aiTestState !is AiTaskState.Loading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_test_connection_btn")
                        ) {
                            if (aiTestState is AiTaskState.Loading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testando conexão com ${selectedProvider.shortLabel}...")
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (selectedProvider == AiProviderOption.NONE) "Selecione um provedor acima para testar"
                                    else "Testar Conexão com IA"
                                )
                            }
                        }

                        when (aiTestState) {
                            is AiTaskState.Success -> {
                                Surface(
                                    color = theme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = aiTestState.data,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.onPrimaryContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            is AiTaskState.Error -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = aiTestState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            else -> {}
                        }

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        SettingsSwitchRow(
                            title = "Organizar texto, figuras e índice automaticamente",
                            subtitle = "Corrige quebras de linha de PDF/EPUB, detecta subcapítulos e descreve imagens/tabelas para o TTS ao abrir o livro",
                            checked = preferences.autoOrganizeOnImport,
                            onCheckedChange = onAutoOrganizeChange,
                            tag = "settings_switch_auto_organize"
                        )
                    }
                }
            }

            // Item 10: Biblioteca & Página Inicial
            item(key = "sec_library") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CollectionsBookmark,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                            Text("Biblioteca & Página Inicial", style = MaterialTheme.typography.titleLarge)
                        }

                        Text(
                            text = "Layout da estante (${LibraryLayoutMode.entries.size} estilos)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LibraryLayoutMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.libraryLayoutMode == mode,
                                    onClick = { onLibraryLayoutChange(mode) },
                                    label = { Text(mode.labelPt, maxLines = 1) },
                                    modifier = Modifier.testTag("library_mode_${mode.name}")
                                )
                            }
                        }
                        if (preferences.libraryLayoutMode.descriptionPt.isNotBlank()) {
                            Text(
                                text = preferences.libraryLayoutMode.descriptionPt,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = "Livros por coluna (Modo Grade / Estante)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0, 1, 2, 3, 4, 5).forEach { cols ->
                                val label = if (cols == 0) "Auto" else "$cols col"
                                FilterChip(
                                    selected = preferences.libraryGridColumns == cols,
                                    onClick = { onLibraryGridColumnsChange(cols) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_columns_$cols")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = preferences.homeTitle,
                            onValueChange = onHomeTitleChange,
                            label = { Text("Título da Página Inicial") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_home_title_input")
                        )

                        SettingsSwitchRow(
                            title = "Painel destaque na página inicial",
                            subtitle = "Exibe o cartão Continuar Lendo no topo da biblioteca",
                            checked = preferences.showHeroOnHome,
                            onCheckedChange = onToggleShowHeroOnHome,
                            tag = "settings_switch_hero_home"
                        )

                        SettingsSwitchRow(
                            title = "Painel de estatísticas na página inicial",
                            subtitle = "Mostra resumo de títulos em andamento, links e concluídos",
                            checked = preferences.showHomeStatsBar,
                            onCheckedChange = onToggleShowHomeStatsBar,
                            tag = "settings_switch_home_stats"
                        )

                        SettingsSwitchRow(
                            title = "Barra de busca na página inicial",
                            subtitle = "Exibe ou oculta o campo de pesquisa na tela inicial",
                            checked = preferences.showHomeSearchBar,
                            onCheckedChange = onToggleShowHomeSearchBar,
                            tag = "settings_switch_home_search"
                        )

                        SettingsSwitchRow(
                            title = "Chips de coleções na página inicial",
                            subtitle = "Permite filtrar rapidamente por Fanfics, Clássicos, eBooks e PDFs",
                            checked = preferences.showHomeFilterChips,
                            onCheckedChange = onToggleShowHomeFilterChips,
                            tag = "settings_switch_home_filters"
                        )

                        SettingsSwitchRow(
                            title = "Barra de progresso nas capas",
                            subtitle = "Mostra a porcentagem de leitura diretamente nas capas dos livros",
                            checked = preferences.showProgressOnCovers,
                            onCheckedChange = onToggleShowProgressOnCovers,
                            tag = "settings_switch_cover_progress"
                        )

                        SettingsSwitchRow(
                            title = "Atualizar fanfics e links ao abrir o app",
                            subtitle = "Verifica novos capítulos automaticamente em fics com atualização ativa",
                            checked = preferences.autoCheckFicsOnStartup,
                            onCheckedChange = onAutoCheckFicsChange,
                            tag = "settings_switch_auto_check_fics"
                        )

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                        Text(
                            text = "Player de Audiolivro & Mini-Player",
                            style = MaterialTheme.typography.titleMedium,
                            color = theme.primary
                        )

                        SettingsSwitchRow(
                            title = "Mini-player flutuante fora do leitor",
                            subtitle = "Mantém controles compactos visíveis na Biblioteca, Notas e Definições enquanto o áudio estiver tocando",
                            checked = preferences.showMiniPlayerOutsideReader,
                            onCheckedChange = onShowMiniPlayerOutsideReaderChange,
                            tag = "settings_switch_mini_player"
                        )

                        SettingsSwitchRow(
                            title = "Modo Player de Música no leitor",
                            subtitle = "Substitui o texto do leitor por um player de audiolivro imersivo",
                            checked = preferences.audiobookPlayerMode,
                            onCheckedChange = onAudiobookPlayerModeChange,
                            tag = "settings_switch_audiobook_player_mode"
                        )

                        SettingsSwitchRow(
                            title = "Mostrar texto sincronizado no Player de Audiolivro",
                            subtitle = "Alterna entre tela apenas com capa/onda ou letras acompanhando a voz",
                            checked = preferences.audiobookPlayerShowText,
                            onCheckedChange = onAudiobookPlayerShowTextChange,
                            tag = "settings_switch_audiobook_show_text"
                        )

                        Text(
                            text = "Estilo do Player de Audiolivro (${AudiobookPlayerLayout.entries.size} layouts)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AudiobookPlayerLayout.entries.forEach { layout ->
                                FilterChip(
                                    selected = preferences.audiobookPlayerLayout == layout,
                                    onClick = { onAudiobookPlayerLayoutChange(layout) },
                                    label = { Text(layout.labelPt, maxLines = 1) },
                                    modifier = Modifier.testTag("settings_player_layout_${layout.name}")
                                )
                            }
                        }
                    }
                }
            }

            // Item 11: Optional Google Account & Cloud Sync
            item(key = "sec_cloud") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(1.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = theme.primaryContainer,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = theme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSignedIn) "Nuvem Conectada" else "Modo Offline (Login Opcional)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isSignedIn) (userEmail ?: "Conta Google sincronizada")
                                    else "Seus livros, destaques e IA funcionam sem login. Conecte uma conta Google apenas se desejar sincronizar entre dispositivos.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }

                        if (pendingSettingsConflict != null) {
                            val remoteDateLabel = remember(pendingSettingsConflict.remoteUpdatedAtMillis) {
                                java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
                                    .format(java.util.Date(pendingSettingsConflict.remoteUpdatedAtMillis))
                            }
                            val diffCategories = pendingSettingsConflict.diffSummary.previewLabels.joinToString(", ")
                            Surface(
                                color = theme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_conflict_banner")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Definições diferentes na nuvem",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = theme.onSurface
                                    )
                                    Text(
                                        text = buildString {
                                            append("${pendingSettingsConflict.diffSummary.changedCount} diferença(s)")
                                            if (diffCategories.isNotBlank()) append(" ($diffCategories)")
                                            append(". Nuvem: $remoteDateLabel · ${com.example.data.local.SettingsBackupCodec.formatByteSize(pendingSettingsConflict.remoteSizeBytes)} | Este telemóvel: ${com.example.data.local.SettingsBackupCodec.formatByteSize(pendingSettingsConflict.localSizeBytes)}.")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = onKeepLocalSettingsConflict,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_conflict_keep_local")
                                        ) {
                                            Text(
                                                text = "Manter deste telemóvel",
                                                maxLines = 2,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                        Button(
                                            onClick = onUseCloudSettingsConflict,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_conflict_use_cloud")
                                        ) {
                                            Text(
                                                text = "Usar da nuvem",
                                                maxLines = 2,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (lastBackupInfo != null) {
                            val backupDateLabel = remember(lastBackupInfo.timestampMillis) {
                                java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
                                    .format(java.util.Date(lastBackupInfo.timestampMillis))
                            }
                            Surface(
                                color = theme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_last_backup_info")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = buildString {
                                            append("Último backup (${lastBackupInfo.channel}): $backupDateLabel")
                                            if (lastBackupInfo.sizeBytes > 0L) {
                                                append(" · ${com.example.data.local.SettingsBackupCodec.formatByteSize(lastBackupInfo.sizeBytes)}")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (isSignedIn) {
                            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
                            Text(
                                text = "O que guardar na sua conta Google",
                                style = MaterialTheme.typography.labelLarge
                            )
                            SettingsSwitchRow(
                                title = "Livros da biblioteca",
                                subtitle = "Sincroniza títulos importados, coleção e detalhes dos livros",
                                checked = preferences.cloudSyncBooksEnabled,
                                onCheckedChange = onCloudSyncBooksChange,
                                tag = "settings_switch_sync_books"
                            )
                            SettingsSwitchRow(
                                title = "Progresso de leitura e marcadores",
                                subtitle = "Salva capítulo atual, página e marcadores entre dispositivos",
                                checked = preferences.cloudSyncProgressEnabled,
                                onCheckedChange = onCloudSyncProgressChange,
                                tag = "settings_switch_sync_progress"
                            )
                            SettingsSwitchRow(
                                title = "Destaques e anotações",
                                subtitle = "Guarda marcações coloridas e notas pessoais na nuvem",
                                checked = preferences.cloudSyncHighlightsEnabled,
                                onCheckedChange = onCloudSyncHighlightsChange,
                                tag = "settings_switch_sync_highlights"
                            )
                            SettingsSwitchRow(
                                title = "Histórico, metas e lembretes",
                                subtitle = "Sincroniza sessões de leitura, status dos livros e agenda entre dispositivos",
                                checked = preferences.cloudSyncHistoryEnabled,
                                onCheckedChange = onCloudSyncHistoryChange,
                                tag = "settings_switch_sync_history"
                            )
                            SettingsSwitchRow(
                                title = "Definições e aparência",
                                subtitle = "Sincroniza tema, fontes, layout, vozes, tradução e hábitos em qualquer telemóvel (sem chaves de API)",
                                checked = preferences.cloudSyncSettingsEnabled,
                                onCheckedChange = onCloudSyncSettingsChange,
                                tag = "settings_switch_sync_settings"
                            )
                            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
                            OutlinedButton(
                                onClick = onSignOut,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("sign_out_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sair da conta Google")
                            }
                            OutlinedButton(
                                onClick = { showConfirmDeleteAccount = true },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("delete_account_button")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Eliminar conta Google e dados da nuvem")
                            }
                        } else {
                            Button(
                                onClick = onSignInClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_google_sign_in_button")
                            ) {
                                Icon(Icons.Rounded.CloudQueue, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Conectar com o Google (Opcional)",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
                        Text(
                            text = "Sincronização alternativa (sem Google)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "O backup automático do Android está ativo para restaurar as definições ao reinstalar com a mesma conta Google do telemóvel. WebDAV e exportação/importação JSON também incluem todas as definições (sem chaves de API ou palavras-passe).",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenWebDavSync,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_webdav_sync_button")
                        ) {
                            Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = theme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Configurar / sincronizar WebDAV")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExportJsonBackup,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_export_json_button")
                            ) {
                                Text("Exportar JSON", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onImportJsonBackup,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_import_json_button")
                            ) {
                                Text("Importar JSON", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmClearOfflineAudio) {
        AlertDialog(
            onDismissRequest = { showConfirmClearOfflineAudio = false },
            title = { Text("Limpar todos os áudios offline?") },
            text = {
                Text(
                    "Isso vai remover todos os capítulos baixados com destaque (${OfflineAudioMetadataStore.formatBytesLabel(totalOfflineAudioBytes)}). Seus livros e marcações permanecem salvos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmClearOfflineAudio = false
                        onClearAllOfflineAudio()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Limpar tudo")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClearOfflineAudio = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showConfirmDeleteAccount) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAccount = false },
            title = { Text("Eliminar conta Google?") },
            text = {
                Text(
                    "Esta ação remove todos os livros, marcadores e destaques guardados na sua nuvem e elimina a sua conta associada ao app. Os arquivos locais do aparelho continuam salvos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteAccount = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Eliminar conta")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAccount = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showPronunciationDialog) {
        PronunciationRulesEditorDialog(
            rules = preferences.pronunciationRules,
            onUpsertRule = onUpsertPronunciationRule,
            onRemoveRule = onRemovePronunciationRule,
            onPreview = onPreviewPronunciation,
            onDismiss = { showPronunciationDialog = false }
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            sleepTimerState = sleepTimerState,
            onStartMinutes = onStartSleepMinutes,
            onStartChapters = onStartSleepChapters,
            onCancelTimer = onCancelSleepTimer,
            onDismiss = { showSleepTimerSheet = false }
        )
    }

    if (showMsNarrationPicker) {
        MsVoicePickerBottomSheet(
            title = "Voz de Narração (Rust Native)",
            voices = audioState.availableMsVoices,
            selectedShortName = preferences.msNarrationVoiceShortName,
            isLoading = audioState.isMsVoicesLoading,
            onRefreshVoices = onRefreshMsVoices,
            onPreviewVoice = { voice -> onPreviewMsVoice(voice.shortName, voice.displayName) },
            onSelectVoice = { voice -> onSelectMsNarrationVoice(voice.shortName) },
            onDismiss = { showMsNarrationPicker = false }
        )
    }

    if (showMsDialoguePicker) {
        MsVoicePickerBottomSheet(
            title = "Voz de Diálogo (Rust Native)",
            voices = audioState.availableMsVoices,
            selectedShortName = preferences.msDialogueVoiceShortName,
            isLoading = audioState.isMsVoicesLoading,
            onRefreshVoices = onRefreshMsVoices,
            onPreviewVoice = { voice -> onPreviewMsVoice(voice.shortName, voice.displayName) },
            onSelectVoice = { voice -> onSelectMsDialogueVoice(voice.shortName) },
            onDismiss = { showMsDialoguePicker = false }
        )
    }

    if (showAndroidNarrationPicker) {
        AndroidVoicePickerBottomSheet(
            title = "Voz de Narração (Android)",
            voices = audioState.availableVoices,
            selectedVoiceName = preferences.ttsVoiceName ?: audioState.activeVoiceName,
            onSelectVoice = { voice -> onSelectTtsVoice(voice.name) },
            onDismiss = { showAndroidNarrationPicker = false }
        )
    }

    if (showAndroidDialoguePicker) {
        AndroidVoicePickerBottomSheet(
            title = "Voz de Diálogo (Android)",
            voices = audioState.availableVoices,
            selectedVoiceName = preferences.androidDialogueVoiceName,
            onSelectVoice = { voice -> onSelectAndroidDialogueVoice(voice.name) },
            onDismiss = { showAndroidDialoguePicker = false }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    val theme = LocalReaderTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

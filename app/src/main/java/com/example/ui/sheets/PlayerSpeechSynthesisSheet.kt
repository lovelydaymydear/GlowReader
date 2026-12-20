package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ReaderPreferences
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.engine.AudioPlaybackUiState
import com.example.engine.GeminiTtsClient
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.scaledIconSize
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSpeechSynthesisSheet(
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    onTtsUseMicrosoftOnlineChange: (Boolean) -> Unit,
    onTtsOnlineBackendChange: (String) -> Unit = {},
    onTtsNeuralOfflineChange: (Boolean) -> Unit = {},
    neuralVoiceActions: NeuralVoiceActions = NeuralVoiceActions(),
    onSwitchTtsEngine: (String) -> Unit,
    onSelectTtsVoice: (String) -> Unit,
    onSelectAndroidDialogueVoice: (String) -> Unit,
    onSelectMsNarrationVoice: (String) -> Unit,
    onSelectMsDialogueVoice: (String) -> Unit,
    onTtsDialogueVoiceEnabledChange: (Boolean) -> Unit,
    onRefreshMsVoices: () -> Unit,
    onPreviewVoice: (isDialogue: Boolean) -> Unit,
    onPreviewMsVoice: (shortName: String, displayName: String) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onTtsReadFiguresAndTablesChange: (Boolean) -> Unit,
    onTtsVoiceQualityChange: (TtsVoiceQuality) -> Unit = {},
    onTtsExpressivenessChange: (TtsExpressiveness) -> Unit = {},
    onTtsSentencePauseMsChange: (Int) -> Unit = {},
    onTtsPreloadChaptersChange: (Boolean) -> Unit = {},
    onTtsPrefetchThreadsChange: (Int) -> Unit = {},
    onTtsUseGeminiExpressiveChange: (Boolean) -> Unit = {},
    onTtsGeminiVoiceNameChange: (String) -> Unit = {},
    onTtsGeminiApiKeyChange: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var showMsNarrationPicker by remember { mutableStateOf(false) }
    var showMsDialoguePicker by remember { mutableStateOf(false) }
    var showAndroidNarrationPicker by remember { mutableStateOf(false) }
    var showAndroidDialoguePicker by remember { mutableStateOf(false) }
    var showGeminiTtsKey by remember { mutableStateOf(false) }

    val activeEngineSummary = remember(
        preferences.ttsUseGeminiExpressive,
        preferences.ttsGeminiVoiceName,
        preferences.ttsNeuralOfflineEnabled,
        preferences.ttsNeuralVoiceId,
        preferences.ttsUseMicrosoftOnline,
        preferences.ttsOnlineBackend,
        preferences.msNarrationVoiceShortName,
        preferences.ttsVoiceName,
        audioState.activeEngineLabel,
        audioState.activeVoiceName,
        audioState.availableMsVoices
    ) {
        when {
            preferences.ttsUseGeminiExpressive -> {
                "Gemini Expressiva • ${preferences.ttsGeminiVoiceName}"
            }
            preferences.ttsNeuralOfflineEnabled -> {
                val preset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(preferences.ttsNeuralVoiceId)
                val voiceLabel = preset?.displayName ?: preferences.ttsNeuralVoiceId
                "Neural Offline • $voiceLabel"
            }
            preferences.ttsUseMicrosoftOnline -> {
                val msVoice = audioState.availableMsVoices.firstOrNull {
                    it.shortName == preferences.msNarrationVoiceShortName
                }
                val backendLabel = if (preferences.ttsOnlineBackend == "MICROSOFT") "Microsoft Sync" else "Rust Native"
                "$backendLabel • ${msVoice?.displayName ?: preferences.msNarrationVoiceShortName}"
            }
            else -> {
                val voice = preferences.ttsVoiceName ?: audioState.activeVoiceName ?: "Padrão"
                "${audioState.activeEngineLabel} • $voice"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 4.dp)
                .testTag("player_speech_synthesis_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = theme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = theme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Síntese de Voz",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = activeEngineSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Salva automaticamente para este livro e como padrão",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurface.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("player_speech_synthesis_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Fechar síntese de voz",
                        modifier = Modifier.size(scaledIconSize(22.dp))
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Motor de Síntese",
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.onSurface
                )

                val isGeminiMode = preferences.ttsUseGeminiExpressive
                val isNeuralMode = !isGeminiMode && preferences.ttsNeuralOfflineEnabled
                val isSystemMode = !isGeminiMode && !isNeuralMode && !preferences.ttsUseMicrosoftOnline
                val isMicrosoftSyncMode = !isGeminiMode && !isNeuralMode && preferences.ttsUseMicrosoftOnline && preferences.ttsOnlineBackend == "MICROSOFT"
                val isRustMode = !isGeminiMode && !isNeuralMode && preferences.ttsUseMicrosoftOnline && !isMicrosoftSyncMode

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = isSystemMode,
                        onClick = {
                            if (isGeminiMode) onTtsUseGeminiExpressiveChange(false)
                            onTtsUseMicrosoftOnlineChange(false)
                        },
                        shape = SegmentedButtonDefaults.itemShape(0, 4),
                        modifier = Modifier.testTag("player_tts_source_android")
                    ) {
                        Text("Sistema", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegmentedButton(
                        selected = isNeuralMode,
                        onClick = {
                            if (isGeminiMode) onTtsUseGeminiExpressiveChange(false)
                            onTtsNeuralOfflineChange(true)
                        },
                        shape = SegmentedButtonDefaults.itemShape(1, 4),
                        modifier = Modifier.testTag("player_tts_source_neural")
                    ) {
                        Text("Neural", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegmentedButton(
                        selected = isRustMode,
                        onClick = {
                            if (isGeminiMode) onTtsUseGeminiExpressiveChange(false)
                            onTtsOnlineBackendChange("RUST")
                        },
                        shape = SegmentedButtonDefaults.itemShape(2, 4),
                        modifier = Modifier.testTag("player_tts_source_rust")
                    ) {
                        Text("Rust", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegmentedButton(
                        selected = isMicrosoftSyncMode,
                        onClick = {
                            if (isGeminiMode) onTtsUseGeminiExpressiveChange(false)
                            onTtsOnlineBackendChange("MICROSOFT")
                        },
                        shape = SegmentedButtonDefaults.itemShape(3, 4),
                        modifier = Modifier.testTag("player_tts_source_microsoft")
                    ) {
                        Text("MS Sync", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                // Gemini Expressive Voices (separate API key from AI/Translation)
                Surface(
                    color = if (isGeminiMode) theme.primaryContainer.copy(alpha = 0.42f) else theme.glassSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isGeminiMode) theme.primary.copy(alpha = 0.65f) else theme.glassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Vozes Expressivas Gemini",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = if (preferences.ttsGeminiApiKey.isBlank()) {
                                            "Usa chave própria separada (não consome sua cota de IA/tradução)"
                                        } else {
                                            "Chave exclusiva salva • Sem silêncio + fallback se atingir cota"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = isGeminiMode,
                                onCheckedChange = onTtsUseGeminiExpressiveChange,
                                modifier = Modifier.testTag("player_tts_source_gemini")
                            )
                        }
                        if (isGeminiMode) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GeminiTtsClient.VOICES.forEach { voice ->
                                    FilterChip(
                                        selected = preferences.ttsGeminiVoiceName.equals(voice.name, ignoreCase = true),
                                        onClick = { onTtsGeminiVoiceNameChange(voice.name) },
                                        label = { Text("${voice.name} · ${voice.tone}", maxLines = 1) },
                                        modifier = Modifier.testTag("player_gemini_voice_${voice.name.lowercase()}")
                                    )
                                }
                            }
                            var keyDraft by remember(preferences.ttsGeminiApiKey) {
                                mutableStateOf(preferences.ttsGeminiApiKey)
                            }
                            OutlinedTextField(
                                value = keyDraft,
                                onValueChange = { keyDraft = it },
                                label = { Text("Chave API Gemini (só para vozes)") },
                                placeholder = { Text("AIza...") },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showGeminiTtsKey = !showGeminiTtsKey }) {
                                        Icon(
                                            imageVector = if (showGeminiTtsKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showGeminiTtsKey) "Ocultar chave" else "Mostrar chave"
                                        )
                                    }
                                },
                                visualTransformation = if (showGeminiTtsKey) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("player_gemini_tts_api_key_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = { onTtsGeminiApiKeyChange(keyDraft) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("player_gemini_tts_api_key_save_btn")
                                ) {
                                    Text("Salvar chave das vozes")
                                }
                            }
                        }
                    }
                }

                if (isGeminiMode) {
                    // Gemini TTS uses its panel above; other engine pickers remain hidden until switched back.
                } else if (isNeuralMode) {
                    NeuralOfflineVoicesSection(
                        preferences = preferences,
                        actions = neuralVoiceActions,
                        dialogueSwitchBlock = {
                            PlayerSynthesisSwitchRow(
                                title = "Voz separada para Diálogos",
                                subtitle = "Usa uma 2ª voz neural nas falas entre aspas ou travessão",
                                checked = preferences.ttsDialogueVoiceEnabled,
                                onCheckedChange = onTtsDialogueVoiceEnabledChange,
                                tag = "player_switch_neural_dialogue_voice"
                            )
                        }
                    )
                } else if (preferences.ttsUseMicrosoftOnline) {
                    val nativeAvailable = remember {
                        runCatching { EdgeTtsNative.canUseNativeNonBlocking() }.getOrDefault(false)
                    }
                    val backendHealthy = isMicrosoftSyncMode || nativeAvailable
                    val selectedNarrationMs = audioState.availableMsVoices.firstOrNull {
                        it.shortName == preferences.msNarrationVoiceShortName
                    }
                    val selectedDialogueMs = audioState.availableMsVoices.firstOrNull {
                        it.shortName == preferences.msDialogueVoiceShortName
                    }

                    Surface(
                        color = if (backendHealthy) theme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = if (backendHealthy) theme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(scaledIconSize(18.dp))
                                )
                                Text(
                                    text = when {
                                        isMicrosoftSyncMode -> "Microsoft Sync • Highlight exato (WordBoundary) • ${audioState.availableMsVoices.size} vozes"
                                        nativeAvailable -> "Rust Native PCM + Sync Acústico/WordBoundary • ${audioState.availableMsVoices.size} vozes"
                                        else -> "Rust indisponível — usando Microsoft Sync direto"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (backendHealthy) theme.onSurface else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            IconButton(
                                onClick = onRefreshMsVoices,
                                enabled = !audioState.isMsVoicesLoading,
                                modifier = Modifier.size(48.dp)
                            ) {
                                if (audioState.isMsVoicesLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Atualizar catálogo de vozes",
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(18.dp))
                                    )
                                }
                            }
                        }
                    }

                    if (!audioState.statusMessage.isNullOrBlank()) {
                        val rawStatus = audioState.statusMessage.orEmpty()
                        val isErrorMsg = rawStatus.contains("erro", ignoreCase = true) ||
                            rawStatus.contains("falha", ignoreCase = true) ||
                            rawStatus.contains("indispon", ignoreCase = true) ||
                            rawStatus.contains("recusou", ignoreCase = true)
                        Text(
                            text = rawStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorMsg) MaterialTheme.colorScheme.error else theme.primary
                        )
                    }

                    // Narration voice card
                    Surface(
                        color = theme.glassSurface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Voz de Narração", style = MaterialTheme.typography.labelLarge)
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
                                        .heightIn(min = 48.dp)
                                        .testTag("player_ms_narration_picker_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(scaledIconSize(16.dp))
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Escolher Voz...", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onPreviewVoice(false) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(scaledIconSize(16.dp))
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Testar")
                                }
                            }
                        }
                    }

                    PlayerSynthesisSwitchRow(
                        title = "Voz separada para Diálogos",
                        subtitle = "Usa uma 2ª voz nas falas entre aspas ou travessão",
                        checked = preferences.ttsDialogueVoiceEnabled,
                        onCheckedChange = onTtsDialogueVoiceEnabledChange,
                        tag = "player_switch_ms_dialogue_voice"
                    )

                    if (preferences.ttsDialogueVoiceEnabled) {
                        Surface(
                            color = theme.glassSurface,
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
                                        imageVector = Icons.Rounded.Forum,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(18.dp))
                                    )
                                    Text("Voz de Diálogo", style = MaterialTheme.typography.labelLarge)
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
                                            .heightIn(min = 48.dp)
                                            .testTag("player_ms_dialogue_picker_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(scaledIconSize(16.dp))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Escolher Voz...", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { onPreviewVoice(true) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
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
                    // Android TTS Engines
                    if (audioState.availableEngines.isNotEmpty()) {
                        Surface(
                            color = theme.glassSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, theme.glassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Motor do Sistema",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                                audioState.availableEngines.forEach { engine ->
                                    val selected = engine.packageName == audioState.activeEnginePackage
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onSwitchTtsEngine(engine.packageName) }
                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                            .testTag("player_tts_engine_${engine.packageName}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = { onSwitchTtsEngine(engine.packageName) }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = engine.label,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                            )
                                            Text(
                                                text = if (engine.isSystemDefault) {
                                                    "Padrão do sistema • ${engine.packageName}"
                                                } else {
                                                    "Externo • ${engine.packageName}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = theme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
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
                            color = theme.glassSurface,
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
                                            .heightIn(min = 48.dp)
                                            .testTag("player_android_narration_picker_btn")
                                    ) {
                                        Text("Escolher Voz (${audioState.availableVoices.size})", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { onPreviewVoice(false) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Testar")
                                    }
                                }
                            }
                        }

                        PlayerSynthesisSwitchRow(
                            title = "Voz separada para Diálogos",
                            subtitle = "Usa uma 2ª voz nas falas entre aspas ou travessão",
                            checked = preferences.ttsDialogueVoiceEnabled,
                            onCheckedChange = onTtsDialogueVoiceEnabledChange,
                            tag = "player_switch_android_dialogue_voice"
                        )

                        if (preferences.ttsDialogueVoiceEnabled) {
                            val currentDialogueAndroid = audioState.availableVoices.firstOrNull {
                                it.name == preferences.androidDialogueVoiceName
                            }
                            Surface(
                                color = theme.glassSurface,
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
                                                .heightIn(min = 48.dp)
                                                .testTag("player_android_dialogue_picker_btn")
                                        ) {
                                            Text("Escolher Voz...", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = { onPreviewVoice(true) },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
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
                            color = theme.glassSurface,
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
                                        text = "${audioState.activeEngineLabel} • Voz padrão do sistema/app externo",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onPreviewVoice(false) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("player_android_test_active_engine_btn")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Testar")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                // Speed presets + slider
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                    Text(
                        text = "Velocidade: ${String.format("%.2fx", preferences.ttsSpeechRate)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.85f, 1.0f, 1.25f, 1.5f, 1.8f, 2.0f).forEach { preset ->
                        FilterChip(
                            selected = abs(preferences.ttsSpeechRate - preset) < 0.04f,
                            onClick = { onSpeechRateChange(preset) },
                            label = { Text("${String.format("%.2g", preset)}x") }
                        )
                    }
                }

                Slider(
                    value = preferences.ttsSpeechRate.coerceIn(0.6f, 2.2f),
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.6f..2.2f
                )

                // Pitch slider
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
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
                    value = preferences.ttsPitch.coerceIn(0.7f, 1.5f),
                    onValueChange = onPitchChange,
                    valueRange = 0.7f..1.5f
                )

                HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                // Qualidade da voz
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HighQuality,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                    Text(
                        text = "Qualidade da Voz (${preferences.ttsVoiceQuality.labelPt})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val qualities = TtsVoiceQuality.entries
                    qualities.forEachIndexed { idx, quality ->
                        SegmentedButton(
                            selected = preferences.ttsVoiceQuality == quality,
                            onClick = { onTtsVoiceQualityChange(quality) },
                            shape = SegmentedButtonDefaults.itemShape(idx, qualities.size),
                            modifier = Modifier.testTag("player_tts_quality_${quality.name}")
                        ) {
                            Text(quality.labelPt, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(
                    text = preferences.ttsVoiceQuality.descriptionPt,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant
                )

                // Expressividade
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TheaterComedy,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                    Text(
                        text = "Expressividade (${preferences.ttsExpressiveness.labelPt})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val levels = TtsExpressiveness.entries
                    levels.forEachIndexed { idx, expr ->
                        SegmentedButton(
                            selected = preferences.ttsExpressiveness == expr,
                            onClick = { onTtsExpressivenessChange(expr) },
                            shape = SegmentedButtonDefaults.itemShape(idx, levels.size),
                            modifier = Modifier.testTag("player_tts_expressiveness_${expr.name}")
                        ) {
                            Text(expr.labelPt, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Pausa entre frases
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(scaledIconSize(20.dp))
                        )
                        Text(
                            text = "Pausa entre frases: ${preferences.ttsSentencePauseMs} ms",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    TextButton(
                        onClick = { onTtsSentencePauseMsChange(160) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("player_tts_pause_reset_btn")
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
                    modifier = Modifier.testTag("player_tts_pause_slider")
                )

                HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                PlayerSynthesisSwitchRow(
                    title = "Pré-gerar capítulos ao narrar",
                    subtitle = "Continua gerando as próximas frases e páginas em segundo plano com progresso na notificação",
                    checked = preferences.ttsPreloadChapters,
                    onCheckedChange = onTtsPreloadChaptersChange,
                    tag = "player_switch_tts_preload"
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
                                    .testTag("player_tts_threads_$value")
                            )
                        }
                    }
                    Text(
                        text = "Online usa até 4 fluxos com decodificação paralela; apps externos usam até 2 filas isoladas; vozes neurais offline otimizam automaticamente por motor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }

                PlayerSynthesisSwitchRow(
                    title = "Narrar imagens, tabelas e figuras",
                    subtitle = "Lê descrições visuais e legendas durante a reprodução contínua",
                    checked = preferences.ttsReadFiguresAndTables,
                    onCheckedChange = onTtsReadFiguresAndTablesChange,
                    tag = "player_switch_tts_figures"
                )

                Spacer(modifier = Modifier.height(6.dp))
            }

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text("Concluir")
            }
        }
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
private fun PlayerSynthesisSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    val theme = LocalReaderTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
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

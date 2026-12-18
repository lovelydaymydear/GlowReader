package com.example.ui.sheets

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.ReaderPreferences
import com.example.engine.NeuralEngineUiState
import com.example.engine.NeuralTtsFamily
import com.example.engine.NeuralVoicePreset
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.scaledIconSize
import java.util.Locale
import kotlin.math.roundToInt

data class NeuralVoiceActions(
    val neuralState: NeuralEngineUiState = NeuralEngineUiState(),
    val onSelectNeuralNarrationVoice: (String) -> Unit = {},
    val onSelectNeuralDialogueVoice: (String?) -> Unit = {},
    val onDownloadKokoroBase: () -> Unit = {},
    val onDeleteKokoroBase: () -> Unit = {},
    val onDownloadParadeePack: (String) -> Unit = {},
    val onDeleteParadeePack: (String) -> Unit = {},
    val onDownloadPhononBase: () -> Unit = {},
    val onDeletePhononBase: () -> Unit = {},
    val onSavePhononHfToken: (String) -> Unit = {},
    val onImportPhononFiles: (List<Uri>) -> Unit = {},
    val onDownloadKittenBase: () -> Unit = {},
    val onDeleteKittenBase: () -> Unit = {},
    val onDownloadNeuralVoice: (String) -> Unit = {},
    val onDeleteNeuralVoice: (String) -> Unit = {},
    val onPreviewNeuralVoice: (voiceId: String, displayName: String) -> Unit = { _, _ -> },
    val onPauseActiveDownload: () -> Unit = {},
    val onDiscardPartialDownload: (String) -> Unit = {}
)

private fun NeuralEngineUiState.partialPercentFor(id: String?): Int {
    if (id == null) return 0
    val raw = partialDownloadProgress[id] ?: return 0
    if (raw <= 0.005f) return 0
    return (raw * 100f).roundToInt().coerceIn(1, 99)
}

@Composable
private fun DiscardPartialDownloadButton(
    downloadId: String,
    enabled: Boolean,
    onDiscard: (String) -> Unit
) {
    IconButton(
        onClick = { onDiscard(downloadId) },
        enabled = enabled,
        modifier = Modifier
            .size(48.dp)
            .testTag("discard_partial_$downloadId")
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Descartar download parcial",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun NeuralOfflineVoicesSection(
    preferences: ReaderPreferences,
    actions: NeuralVoiceActions,
    dialogueSwitchBlock: @Composable () -> Unit
) {
    val theme = LocalReaderTheme.current
    val neuralState = actions.neuralState
    var showNarrationPicker by remember { mutableStateOf(false) }
    var showDialoguePicker by remember { mutableStateOf(false) }
    var showCreatorCredits by remember { mutableStateOf(false) }
    var showPhononAuthDialog by remember { mutableStateOf(false) }

    val selectedNarrationPreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(preferences.ttsNeuralVoiceId)
    val selectedDialoguePreset = OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(preferences.ttsNeuralDialogueVoiceId)

    val isKokoroBaseDownloading = neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID
    val isParadeePtDownloading = neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID
    val isParadeeMultiDownloading = neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID
    val paradeePtTotal = remember {
        OfflineNeuralVoiceCatalog.paradeeVoicesForPack(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR).size
    }
    val phononBaseId = OfflineNeuralVoiceCatalog.phononBaseModelId(OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG)
    val isPhononBaseDownloading = neuralState.activeDownloadId == phononBaseId
    val isPhononImporting = neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.PHONON_IMPORT_ACTION_ID
    val isPhononBusy = isPhononBaseDownloading || isPhononImporting
    val isPhononPtReady = OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG in neuralState.phononReadyLangs
    val isPhononMultilingual = neuralState.isPhononMultilingualReady
    val phononFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            actions.onImportPhononFiles(uris)
        }
    }
    val isKittenBaseDownloading = neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID
    val isKittenReady = neuralState.isKittenBaseReady

    // Kokoro base + Offline inventory status card
    Surface(
        color = theme.primaryContainer.copy(alpha = 0.42f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(scaledIconSize(20.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vozes Neurais 100% Offline (ONNX)",
                        style = MaterialTheme.typography.labelLarge,
                        color = theme.onSurface
                    )
                    val readyCount = neuralState.downloadedVoiceIds.size
                    val storageLabel = String.format(Locale.US, "%.1f MB em uso", neuralState.storageUsedMb)
                    Text(
                        text = "Kokoro INT8 • Paradee-8M • Piper VITS • Phonon • Kitten • $readyCount prontas ($storageLabel)",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurface.copy(alpha = 0.8f)
                    )
                }
            }

            if (neuralState.activeDownloadId != null) {
                val pct = (neuralState.activeDownloadProgress * 100).toInt().coerceIn(0, 100)
                val canPause = neuralState.activeDownloadId != OfflineNeuralVoiceCatalog.PHONON_IMPORT_ACTION_ID
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { neuralState.activeDownloadProgress.coerceIn(0.02f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (canPause) {
                                "Baixando modelo offline... $pct% • progresso salvo"
                            } else {
                                "Importando modelo offline... $pct%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        if (canPause) {
                            TextButton(
                                onClick = actions.onPauseActiveDownload,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("pause_neural_download_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pausar")
                            }
                        }
                    }
                }
            }

            // Kokoro-82M Original (INT8) — Sherpa-ONNX
            if (neuralState.isKokoroBaseReady && neuralState.isKokoroInt8Installed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Kokoro-82M Original (INT8) instalado",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
                        )
                    }
                    TextButton(
                        onClick = actions.onDeleteKokoroBase,
                        enabled = neuralState.activeDownloadId == null,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("delete_kokoro_base_btn")
                    ) {
                        Text("Remover")
                    }
                }
            } else if (neuralState.isKokoroBaseReady && !neuralState.isKokoroInt8Installed) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Kokoro-82M FP32 instalado (recomendado trocar para INT8)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = actions.onDownloadKokoroBase,
                            enabled = !isKokoroBaseDownloading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("switch_kokoro_int8_btn")
                        ) {
                            if (isKokoroBaseDownloading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Atualizando...")
                            } else {
                                val kokoroPartialPct = neuralState.partialPercentFor(OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID)
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (kokoroPartialPct > 0) "Continuar INT8 ($kokoroPartialPct%)" else "Trocar p/ INT8 (~132 MB)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        TextButton(
                            onClick = actions.onDeleteKokoroBase,
                            enabled = neuralState.activeDownloadId == null,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("delete_kokoro_base_btn")
                        ) {
                            Text("Remover")
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val kokoroPartialPct = neuralState.partialPercentFor(OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID)
                    Button(
                        onClick = actions.onDownloadKokoroBase,
                        enabled = !isKokoroBaseDownloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_kokoro_base_btn")
                    ) {
                        if (isKokoroBaseDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Baixando...")
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (kokoroPartialPct > 0) {
                                    "Continuar Kokoro INT8 ($kokoroPartialPct%)"
                                } else {
                                    "Baixar Kokoro Original INT8 (~132 MB)"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (kokoroPartialPct > 0 && !isKokoroBaseDownloading) {
                        DiscardPartialDownloadButton(
                            downloadId = OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID,
                            enabled = neuralState.activeDownloadId == null,
                            onDiscard = actions.onDiscardPartialDownload
                        )
                    }
                }
            }
            Text(
                text = "Kokoro-82M Original quantizado INT8 (Hexgrad / Sherpa-ONNX): ~132 MB, mais rápido e leve para celular.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurface.copy(alpha = 0.7f)
            )

            HorizontalDivider(color = theme.glassBorder.copy(alpha = 0.6f))

            // Paradee-8M (ONNX Runtime) — independent ultra-fast synthesizer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (neuralState.isParadeePtBrReady) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Paradee-8M PT-BR instalado (Dora e Alex)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
                        )
                    }
                    TextButton(
                        onClick = { actions.onDeleteParadeePack(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR) },
                        enabled = neuralState.activeDownloadId == null,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("delete_paradee_pt_br_btn")
                    ) {
                        Text("Remover")
                    }
                } else {
                    val paradeePtPartialPct = neuralState.partialPercentFor(OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID)
                    OutlinedButton(
                        onClick = { actions.onDownloadParadeePack(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR) },
                        enabled = !isParadeePtDownloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_paradee_pt_br_btn")
                    ) {
                        if (isParadeePtDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Baixando...")
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            val label = when {
                                paradeePtPartialPct > 0 -> "Continuar Paradee PT-BR ($paradeePtPartialPct%)"
                                neuralState.paradeePtBrInstalledCount > 0 ->
                                    "Completar Paradee PT-BR (${neuralState.paradeePtBrInstalledCount}/$paradeePtTotal)"
                                else -> "Baixar Paradee PT-BR (~17 MB • 2 vozes)"
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (neuralState.paradeePtBrInstalledCount > 0) {
                        TextButton(
                            onClick = { actions.onDeleteParadeePack(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR) },
                            enabled = neuralState.activeDownloadId == null,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("delete_paradee_pt_br_btn")
                        ) {
                            Text("Remover")
                        }
                    } else if (paradeePtPartialPct > 0 && !isParadeePtDownloading) {
                        DiscardPartialDownloadButton(
                            downloadId = OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID,
                            enabled = neuralState.activeDownloadId == null,
                            onDiscard = actions.onDiscardPartialDownload
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (neuralState.isParadeeMultiReady) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Paradee-8M v1.3 instalado (8 vozes)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
                        )
                    }
                    TextButton(
                        onClick = { actions.onDeleteParadeePack(OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI) },
                        enabled = neuralState.activeDownloadId == null,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("delete_paradee_multi_btn")
                    ) {
                        Text("Remover")
                    }
                } else {
                    val paradeeMultiPartialPct = neuralState.partialPercentFor(OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID)
                    OutlinedButton(
                        onClick = { actions.onDownloadParadeePack(OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI) },
                        enabled = !isParadeeMultiDownloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_paradee_multi_btn")
                    ) {
                        if (isParadeeMultiDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Baixando...")
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (paradeeMultiPartialPct > 0) {
                                    "Continuar Paradee v1.3 ($paradeeMultiPartialPct%)"
                                } else {
                                    "Baixar Paradee v1.3 (~9 MB • 8 vozes)"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (paradeeMultiPartialPct > 0 && !isParadeeMultiDownloading) {
                        DiscardPartialDownloadButton(
                            downloadId = OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID,
                            enabled = neuralState.activeDownloadId == null,
                            onDiscard = actions.onDiscardPartialDownload
                        )
                    }
                }
            }
            Text(
                text = "Paradee-8M (ONNX Runtime): motor separado de 8M (~25–60× mais rápido que tempo real em CPU). PT-BR traz Dora e Alex; v1.3 traz 8 vozes em EN, ES, FR e HI. Não compartilha arquivos com o Kokoro.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurface.copy(alpha = 0.7f)
            )

            HorizontalDivider(color = theme.glassBorder.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isPhononPtReady) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isPhononMultilingual) {
                                "Phonon Multilíngue instalado (PT/EN/ES/FR/DE)"
                            } else {
                                "Phonon Português instalado"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
                        )
                    }
                    TextButton(
                        onClick = actions.onDeletePhononBase,
                        enabled = neuralState.activeDownloadId == null,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("delete_phonon_base_btn")
                    ) {
                        Text("Remover")
                    }
                } else {
                    val phononPartialPct = neuralState.partialPercentFor(phononBaseId)
                    OutlinedButton(
                        onClick = {
                            if (neuralState.hasPhononHfToken) {
                                actions.onDownloadPhononBase()
                            } else {
                                showPhononAuthDialog = true
                            }
                        },
                        enabled = !isPhononBusy && neuralState.activeDownloadId == null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_phonon_base_btn")
                    ) {
                        if (isPhononBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isPhononImporting) "Importando..." else "Baixando...")
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    phononPartialPct > 0 -> "Continuar Phonon ($phononPartialPct%)"
                                    neuralState.hasPhononHfToken -> "Baixar Phonon PT (~75 MB)"
                                    else -> "Instalar Phonon (~75 MB)"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (phononPartialPct > 0 && !isPhononBusy) {
                        DiscardPartialDownloadButton(
                            downloadId = phononBaseId,
                            enabled = neuralState.activeDownloadId == null,
                            onDiscard = actions.onDiscardPartialDownload
                        )
                    }
                    OutlinedButton(
                        onClick = { phononFilePicker.launch(arrayOf("*/*")) },
                        enabled = !isPhononBusy && neuralState.activeDownloadId == null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("import_phonon_files_btn")
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = "Importar arquivos do Phonon", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Importar")
                    }
                }
            }
            if (isPhononImporting) {
                LinearProgressIndicator(
                    progress = { neuralState.activeDownloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = if (isPhononPtReady) {
                    "Phonon (Gradium): modelo base pronto offline. As vozes individuais baixam direto no app sem token."
                } else {
                    "Phonon (Gradium): config e tokenizador multilíngue (PT/EN/ES/FR/DE) já integrados. Os pesos (model.q8.gguf, ~75 MB) são restritos no Hugging Face (CC BY-NC 4.0): baixe no navegador e toque em Importar (sem token), ou salve um token. As vozes individuais baixam direto sem token."
                },
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurface.copy(alpha = 0.72f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { showPhononAuthDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("phonon_setup_dialog_btn")
                ) {
                    Text(
                        when {
                            neuralState.hasPhononHfToken -> "Token salvo • alterar ou importar sem token"
                            isPhononPtReady -> "Importar outro arquivo ou configurar token"
                            else -> "Como baixar sem token / usar token"
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isKittenReady) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Kitten TTS 2 Nano Português instalado",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
                        )
                    }
                    TextButton(
                        onClick = actions.onDeleteKittenBase,
                        enabled = neuralState.activeDownloadId == null
                    ) {
                        Text("Remover")
                    }
                } else {
                    val kittenPartialPct = neuralState.partialPercentFor(OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID)
                    OutlinedButton(
                        onClick = actions.onDownloadKittenBase,
                        enabled = !isKittenBaseDownloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_kitten_base_btn")
                    ) {
                        if (isKittenBaseDownloading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Baixando...")
                        } else {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (kittenPartialPct > 0) {
                                    "Continuar Kitten ($kittenPartialPct%)"
                                } else {
                                    "Baixar Kitten TTS 2 Nano (~21 MB)"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (kittenPartialPct > 0 && !isKittenBaseDownloading) {
                        DiscardPartialDownloadButton(
                            downloadId = OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID,
                            enabled = neuralState.activeDownloadId == null,
                            onDiscard = actions.onDiscardPartialDownload
                        )
                    }
                }
            }
            Text(
                text = "Kitten TTS 2 Nano (KittenML): modelo leve de 17M com 4 vozes em português do Brasil (Juliana, Larissa, Gustavo, Caio), offline em CPU.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurface.copy(alpha = 0.7f)
            )

            if (!neuralState.lastError.isNullOrBlank()) {
                Text(
                    text = neuralState.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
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
            Text("Voz Neural de Narração", style = MaterialTheme.typography.labelLarge)
            val narSummary = if (selectedNarrationPreset != null) {
                "${selectedNarrationPreset.displayName} • ${selectedNarrationPreset.family.shortLabel} • ${selectedNarrationPreset.languageLabelPt}"
            } else {
                preferences.ttsNeuralVoiceId
            }
            val resolvedNarId = selectedNarrationPreset?.id ?: preferences.ttsNeuralVoiceId
            val narReady = resolvedNarId in actions.neuralState.downloadedVoiceIds
            Text(
                text = narSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onSurface
            )
            Text(
                text = if (narReady) {
                    "Pronta para leitura 100% offline com sync por palavra"
                } else {
                    "Pacote ainda não baixado — toque em Escolher Voz para baixar"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (narReady) theme.primary else MaterialTheme.colorScheme.error
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showNarrationPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("neural_narration_picker_btn")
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
                    onClick = {
                        val disp = selectedNarrationPreset?.displayName ?: "Voz Neural"
                        actions.onPreviewNeuralVoice(preferences.ttsNeuralVoiceId, disp)
                    },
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

    // Creator Credits button
    OutlinedButton(
        onClick = { showCreatorCredits = true },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("open_neural_credits_btn")
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            modifier = Modifier.size(scaledIconSize(17.dp))
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("Créditos aos Criadores & Licenças", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    dialogueSwitchBlock()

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
                    Text("Voz Neural de Diálogo", style = MaterialTheme.typography.labelLarge)
                }
                val diaSummary = if (selectedDialoguePreset != null) {
                    "${selectedDialoguePreset.displayName} • ${selectedDialoguePreset.family.shortLabel} • ${selectedDialoguePreset.languageLabelPt}"
                } else {
                    "Selecione uma 2ª voz neural para diálogos"
                }
                Text(
                    text = diaSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showDialoguePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("neural_dialogue_picker_btn")
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Escolher Voz...", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val id = preferences.ttsNeuralDialogueVoiceId ?: preferences.ttsNeuralVoiceId
                            val disp = selectedDialoguePreset?.displayName ?: "Voz Diálogo"
                            actions.onPreviewNeuralVoice(id, disp)
                        },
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

    if (showNarrationPicker) {
        NeuralVoicePickerDialog(
            title = "Voz Neural de Narração",
            currentVoiceId = preferences.ttsNeuralVoiceId,
            actions = actions,
            onSelectVoice = { id ->
                actions.onSelectNeuralNarrationVoice(id)
                showNarrationPicker = false
            },
            onDismiss = { showNarrationPicker = false }
        )
    }

    if (showDialoguePicker) {
        NeuralVoicePickerDialog(
            title = "Voz Neural de Diálogo",
            currentVoiceId = preferences.ttsNeuralDialogueVoiceId ?: preferences.ttsNeuralVoiceId,
            actions = actions,
            onSelectVoice = { id ->
                actions.onSelectNeuralDialogueVoice(id)
                showDialoguePicker = false
            },
            onDismiss = { showDialoguePicker = false }
        )
    }

    if (showCreatorCredits) {
        NeuralCreatorCreditsDialog(onDismiss = { showCreatorCredits = false })
    }

    if (showPhononAuthDialog) {
        PhononHuggingFaceDialog(
            hasSavedToken = neuralState.hasPhononHfToken,
            onImportFiles = {
                showPhononAuthDialog = false
                phononFilePicker.launch(arrayOf("*/*"))
            },
            onSaveToken = { token ->
                actions.onSavePhononHfToken(token)
                showPhononAuthDialog = false
            },
            onDismiss = { showPhononAuthDialog = false }
        )
    }
}

@Composable
private fun PhononHuggingFaceDialog(
    hasSavedToken: Boolean,
    onImportFiles: () -> Unit,
    onSaveToken: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val theme = LocalReaderTheme.current
    var tokenInput by remember { mutableStateOf("") }
    val ptRepoUrl = OfflineNeuralVoiceCatalog.phononRepoUrl(OfflineNeuralVoiceCatalog.PHONON_DEFAULT_LANG)
    val multiFilesUrl = OfflineNeuralVoiceCatalog.PHONON_MULTILINGUAL_FILES_URL

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.surface,
        title = {
            Text(
                text = "Instalar Phonon (sem token ou com token)",
                style = MaterialTheme.typography.titleMedium,
                color = theme.onSurface
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Surface(
                    color = theme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "Opção 1: Sem token (recomendado)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = theme.onSurface
                        )
                        Text(
                            text = "O config.json e o tokenizer.json do Phonon 40m Multilíngue (PT, EN, ES, FR e DE) já estão integrados no app. Só falta o arquivo de pesos neurais (~75 MB), que o Hugging Face exige baixar logado.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurface.copy(alpha = 0.88f)
                        )
                        Text(
                            text = "1. Toque em 'Abrir arquivos no navegador', entre na sua conta do Hugging Face e aceite os termos (se ainda não aceitou).\n2. Baixe apenas o arquivo model.q8.gguf (~75 MB) ou model.safetensors (~122 MB). Não use model.q4k.gguf.\n3. Volte e toque em 'Selecionar arquivo baixado'. Depois disso, todas as vozes individuais baixam direto no app sem token.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurface.copy(alpha = 0.82f)
                        )
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(multiFilesUrl)))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_phonon_multilingual_btn")
                        ) {
                            Text("Abrir arquivos no navegador")
                        }
                        Button(
                            onClick = onImportFiles,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("dialog_import_phonon_btn")
                        ) {
                            Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Selecionar arquivo baixado")
                        }
                        Text(
                            text = "Se baixou o modelo só de português (phonon-40m-pt), selecione config.json, tokenizer.json e model.q8.gguf juntos.",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurface.copy(alpha = 0.68f)
                        )
                    }
                }

                HorizontalDivider(color = theme.onSurface.copy(alpha = 0.12f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Opção 2: Download automático com token",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onSurface
                    )
                    Text(
                        text = "1. Aceite os termos do modelo PT no Hugging Face.\n2. Crie um token de leitura em huggingface.co/settings/tokens.\n3. Cole abaixo, salve e toque em 'Baixar Phonon PT'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurface.copy(alpha = 0.82f)
                    )
                    if (hasSavedToken) {
                        Text(
                            text = "Já existe um token salvo no app. Informe outro para substituir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ptRepoUrl)))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_phonon_pt_terms_btn")
                    ) {
                        Text("Abrir página de termos (PT)")
                    }
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("Token do Hugging Face (hf_...)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phonon_hf_token_input")
                    )
                    Text(
                        text = "Vozes em inglês (Phonon 31m EN) já são públicas e baixam direto sem token.",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurface.copy(alpha = 0.65f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveToken(tokenInput.trim()) },
                enabled = tokenInput.isNotBlank(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_phonon_token_btn")
            ) {
                Text("Salvar token")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Fechar")
            }
        }
    )
}

@Composable
private fun NeuralVoicePickerDialog(
    title: String,
    currentVoiceId: String,
    actions: NeuralVoiceActions,
    onSelectVoice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val neuralState = actions.neuralState
    val resolvedCurrentId = remember(currentVoiceId) {
        OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(currentVoiceId)?.id ?: currentVoiceId
    }
    var search by remember { mutableStateOf("") }
    var selectedFamilyFilter by remember { mutableStateOf("ALL") } // ALL, KOKORO, PARADEE, PARLER, PHONON, KITTEN
    var selectedLangFilter by remember { mutableStateOf("ALL") }

    val langFilters = remember { OfflineNeuralVoiceCatalog.availableLanguageFilters() }
    val filteredPresets = remember(search, selectedFamilyFilter, selectedLangFilter) {
        OfflineNeuralVoiceCatalog.ALL_VOICES.filter { v ->
            val famOk = selectedFamilyFilter == "ALL" || v.family.id == selectedFamilyFilter
            val langOk = selectedLangFilter == "ALL" || v.languageCode.startsWith(selectedLangFilter, ignoreCase = true)
            val qOk = search.isBlank() ||
                v.displayName.contains(search, ignoreCase = true) ||
                v.languageLabelPt.contains(search, ignoreCase = true) ||
                v.styleNotePt.contains(search, ignoreCase = true)
            famOk && langOk && qOk
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, theme.glassBorder),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp)
                .padding(8.dp)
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = "${OfflineNeuralVoiceCatalog.ALL_VOICES.size} vozes • ${langFilters.size - 1} idiomas",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar catálogo")
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Buscar por nome, idioma ou estilo...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Family filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "ALL" to "Todas",
                        "KOKORO" to "Kokoro Original",
                        "PARADEE" to "Paradee-8M",
                        "PARLER" to "Piper VITS",
                        "PHONON" to "Phonon (Gradium)",
                        "KITTEN" to "Kitten TTS 2 Nano"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = selectedFamilyFilter == key,
                            onClick = { selectedFamilyFilter = key },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("neural_family_chip_$key")
                        )
                    }
                }

                // Language filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    langFilters.forEach { (prefix, label) ->
                        FilterChip(
                            selected = selectedLangFilter == prefix,
                            onClick = { selectedLangFilter = prefix },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredPresets, key = { it.id }) { voice ->
                        val paradeePackActionId = if (voice.isParadeeBacked) {
                            if (voice.paradeePackKey.equals(OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR, ignoreCase = true)) {
                                OfflineNeuralVoiceCatalog.PARADEE_PT_BR_BASE_MODEL_ID
                            } else {
                                OfflineNeuralVoiceCatalog.PARADEE_MULTI_BASE_MODEL_ID
                            }
                        } else null
                        val phononActionId = if (voice.isPhononBacked) {
                            OfflineNeuralVoiceCatalog.phononBaseModelId(voice.phononModelLang.lowercase())
                        } else null
                        val rowPartialPct = listOfNotNull(
                            voice.id,
                            paradeePackActionId,
                            if (voice.isKokoroBacked) OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID else null,
                            if (voice.isKittenBacked) OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID else null,
                            phononActionId
                        ).maxOfOrNull { neuralState.partialPercentFor(it) } ?: 0
                        NeuralPresetVoiceRow(
                            voice = voice,
                            isSelected = voice.id == currentVoiceId || voice.id == resolvedCurrentId,
                            isDownloaded = voice.id in neuralState.downloadedVoiceIds,
                            isPhononBaseReady = voice.isPhononBacked &&
                                voice.phononModelLang.lowercase() in neuralState.phononReadyLangs,
                            isDownloadingThis = neuralState.activeDownloadId == voice.id ||
                                (paradeePackActionId != null && neuralState.activeDownloadId == paradeePackActionId) ||
                                (voice.isKokoroBacked && neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.KOKORO_BASE_MODEL_ID) ||
                                (voice.isKittenBacked && neuralState.activeDownloadId == OfflineNeuralVoiceCatalog.KITTEN_BASE_MODEL_ID) ||
                                (phononActionId != null && neuralState.activeDownloadId == phononActionId),
                            downloadProgress = neuralState.activeDownloadProgress,
                            partialPercent = rowPartialPct,
                            anyDownloading = neuralState.activeDownloadId != null,
                            onDownload = { actions.onDownloadNeuralVoice(voice.id) },
                            onPauseDownload = actions.onPauseActiveDownload,
                            onDelete = { actions.onDeleteNeuralVoice(voice.id) },
                            onPreview = { actions.onPreviewNeuralVoice(voice.id, voice.displayName) },
                            onSelect = { onSelectVoice(voice.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NeuralPresetVoiceRow(
    voice: NeuralVoicePreset,
    isSelected: Boolean,
    isDownloaded: Boolean,
    isPhononBaseReady: Boolean = false,
    isDownloadingThis: Boolean,
    downloadProgress: Float,
    partialPercent: Int = 0,
    anyDownloading: Boolean,
    onDownload: () -> Unit,
    onPauseDownload: () -> Unit = {},
    onDelete: () -> Unit,
    onPreview: () -> Unit,
    onSelect: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val selectOrDownloadIfMissing = {
        onSelect()
        if (!isDownloaded && !isDownloadingThis) {
            onDownload()
        }
    }
    Surface(
        color = if (isSelected) theme.primaryContainer.copy(alpha = 0.5f) else theme.glassSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isSelected) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { selectOrDownloadIfMissing() }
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = voice.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onSurface
                    )
                    Text(
                        text = "${voice.family.shortLabel} • ${voice.languageLabelPt} • ${voice.gender}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary
                    )
                }
                Surface(
                    color = if (isDownloaded) theme.primary.copy(alpha = 0.16f) else theme.surface,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = when {
                            isDownloaded -> "Offline"
                            voice.isPhononBacked && isPhononBaseReady -> "~0,3 MB"
                            else -> "~${voice.estimatedMb} MB"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDownloaded) theme.primary else theme.onSurface.copy(alpha = 0.72f),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = voice.styleNotePt,
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurface.copy(alpha = 0.78f)
            )

            if (isDownloadingThis) {
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0.02f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDownloaded) {
                    OutlinedButton(
                        onClick = onPreview,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("preview_voice_${voice.id}")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Testar")
                    }
                    Button(
                        onClick = onSelect,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("use_voice_${voice.id}")
                    ) {
                        Text(if (isSelected) "Selecionada" else "Usar Voz")
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("delete_voice_${voice.id}")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover pacote")
                    }
                } else {
                    OutlinedButton(
                        onClick = onDownload,
                        enabled = !isDownloadingThis,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("download_voice_${voice.id}")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                isDownloadingThis -> "Baixando (${(downloadProgress * 100f).roundToInt().coerceIn(0, 100)}%)..."
                                partialPercent > 0 -> "Continuar ($partialPercent%)"
                                voice.isParadeeBacked -> "Baixar Paradee (~${voice.estimatedMb} MB)"
                                voice.isKokoroBacked -> "Baixar Kokoro INT8"
                                voice.isPhononBacked && isPhononBaseReady -> "Baixar voz (sem token)"
                                voice.isPhononBacked && voice.phononModelLang.lowercase() == "en" -> "Baixar Phonon EN (sem token)"
                                voice.isPhononBacked -> "Baixar Phonon (modelo + voz)"
                                else -> "Baixar (~${voice.estimatedMb} MB)"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isDownloadingThis) {
                        TextButton(
                            onClick = onPauseDownload,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pause_voice_${voice.id}")
                        ) {
                            Text("Pausar")
                        }
                    } else {
                        TextButton(
                            onClick = { selectOrDownloadIfMissing() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("select_voice_${voice.id}")
                        ) {
                            Text(if (partialPercent > 0) "Usar e Continuar" else "Usar e Baixar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NeuralCreatorCreditsDialog(
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, theme.glassBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 640.dp)
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Créditos aos Criadores & Licenças",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = "Projetos open-source que tornam possíveis as vozes offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar créditos")
                    }
                }

                OfflineNeuralVoiceCatalog.CREATOR_CREDITS.forEach { credit ->
                    Surface(
                        color = theme.glassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = credit.projectName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = theme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = theme.primaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = credit.license,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Autores: ${credit.authors}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = theme.primary
                            )
                            Text(
                                text = credit.rolePt,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurface.copy(alpha = 0.85f)
                            )
                            Text(
                                text = credit.sourceRepo,
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                Surface(
                    color = theme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Toda a síntese neural é executada localmente no aparelho via ONNX Runtime, preservando sua privacidade mesmo sem conexão.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Fechar")
                }
            }
        }
    }
}

package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.testTag
import com.example.data.local.ReaderPreferences
import com.example.engine.AudioPlaybackUiState
import com.example.engine.MsNeuralVoice
import com.example.engine.OfflineNeuralVoiceCatalog
import com.example.engine.TtsVoiceOption
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.scaledIconSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MsVoicePickerBottomSheet(
    title: String,
    voices: List<MsNeuralVoice>,
    selectedShortName: String,
    isLoading: Boolean,
    onRefreshVoices: () -> Unit,
    onPreviewVoice: (MsNeuralVoice) -> Unit,
    onSelectVoice: (MsNeuralVoice) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var search by remember { mutableStateOf("") }
    var selectedLangFilter by remember { mutableStateOf("Todos") }

    val languageGroups = remember(voices) {
        val primary = listOf("Todos", "Multilíngue", "Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano", "Japonês")
        val others = voices.map { it.languageLabelPt.substringBefore(" (") }
            .distinct()
            .filter { it !in primary }
            .sorted()
        primary + others
    }

    val filtered = remember(voices, search, selectedLangFilter) {
        voices.filter { v ->
            val matchesLang = when (selectedLangFilter) {
                "Todos" -> true
                "Multilíngue" -> v.shortName.contains("Multilingual", ignoreCase = true) ||
                    v.displayName.contains("Multilíngue", ignoreCase = true)
                else -> v.languageLabelPt.startsWith(selectedLangFilter, ignoreCase = true)
            }
            val q = search.trim()
            val matchesSearch = q.isBlank() ||
                v.displayName.contains(q, ignoreCase = true) ||
                v.shortName.contains(q, ignoreCase = true) ||
                v.languageLabelPt.contains(q, ignoreCase = true) ||
                v.locale.contains(q, ignoreCase = true) ||
                v.gender.contains(q, ignoreCase = true)
            matchesLang && matchesSearch
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${filtered.size} de ${voices.size} vozes neurais disponíveis",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshVoices, enabled = !isLoading) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Atualizar catálogo Microsoft",
                            tint = theme.primary,
                            modifier = Modifier.size(scaledIconSize(20.dp))
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar", modifier = Modifier.size(scaledIconSize(20.dp)))
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar idioma ou nome (ex.: Ava, Andrew, William)...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(scaledIconSize(20.dp))) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                languageGroups.forEach { lang ->
                    FilterChip(
                        selected = selectedLangFilter == lang,
                        onClick = { selectedLangFilter = lang },
                        label = { Text(lang, maxLines = 1) }
                    )
                }
            }

            if (selectedLangFilter == "Multilíngue") {
                Surface(
                    color = theme.primary.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "O serviço gratuito da Microsoft expõe atualmente apenas estas vozes multilíngues reais. Remy, Giuseppe, Vivienne, Florian, Seraphina e Thalita foram convertidas pela Microsoft para vozes de idioma único nesse servidor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.shortName }) { voice ->
                    val isSelected = voice.shortName == selectedShortName
                    Surface(
                        color = if (isSelected) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) theme.primary else theme.glassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onSelectVoice(voice)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = voice.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                    )
                                    Surface(
                                        color = theme.primary.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = voice.gender,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${voice.languageLabelPt} • ${voice.shortName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onPreviewVoice(voice) }) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Testar voz ${voice.displayName}",
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(20.dp))
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selecionada",
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(20.dp))
                                    )
                                }
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(14.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AndroidVoicePickerBottomSheet(
    title: String,
    voices: List<TtsVoiceOption>,
    selectedVoiceName: String?,
    onSelectVoice: (TtsVoiceOption) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var search by remember { mutableStateOf("") }
    val filtered = remember(voices, search) {
        val q = search.trim()
        if (q.isBlank()) voices
        else voices.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.localeLabel.contains(q, ignoreCase = true)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDismiss) { Text("Fechar") }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Filtrar idioma ou voz Android...", maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.name }) { voice ->
                    val isSelected = voice.name == selectedVoiceName
                    Surface(
                        color = if (isSelected) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) theme.primary else theme.glassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectVoice(voice)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = voice.localeLabel.ifBlank { "Idioma padrão" },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                )
                                Text(
                                    text = voice.name + if (voice.isNetworkRequired) " • Online" else " • Local",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selecionada",
                                    tint = theme.primary,
                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(14.dp)) }
            }
        }
    }
}

data class TranslationVoiceActions(
    val onAutoVoiceChange: (Boolean) -> Unit = {},
    val onDialogueVoiceEnabledChange: (Boolean) -> Unit = {},
    val onSelectMsVoice: (String) -> Unit = {},
    val onSelectAndroidVoice: (String) -> Unit = {},
    val onSelectNeuralVoice: (String) -> Unit = {},
    val onSelectMsDialogueVoice: (String) -> Unit = {},
    val onSelectAndroidDialogueVoice: (String) -> Unit = {},
    val onSelectNeuralDialogueVoice: (String) -> Unit = {},
    val onRefreshMsVoices: () -> Unit = {},
    val onPreviewMsVoice: (shortName: String, displayName: String) -> Unit = { _, _ -> },
    val onPreviewNeuralVoice: (voiceId: String, displayName: String) -> Unit = { _, _ -> },
    val onPreviewTranslationVoice: () -> Unit = {},
    val onPreviewTranslationDialogueVoice: () -> Unit = {},
    val readyNeuralVoiceIds: Set<String> = emptySet()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeuralTranslationVoicePickerBottomSheet(
    title: String,
    selectedVoiceId: String,
    readyVoiceIds: Set<String>,
    onPreviewVoice: (voiceId: String, displayName: String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var search by remember { mutableStateOf("") }
    var selectedLangFilter by remember { mutableStateOf("ALL") }
    val langFilters = remember { OfflineNeuralVoiceCatalog.availableLanguageFilters() }

    val filtered = remember(search, selectedLangFilter, readyVoiceIds) {
        val q = search.trim()
        OfflineNeuralVoiceCatalog.ALL_VOICES.filter { preset ->
            val matchesLang = selectedLangFilter == "ALL" ||
                preset.languageCode.substringBefore('-').equals(selectedLangFilter, ignoreCase = true)
            val matchesSearch = q.isBlank() ||
                preset.displayName.contains(q, ignoreCase = true) ||
                preset.languageLabelPt.contains(q, ignoreCase = true) ||
                preset.id.contains(q, ignoreCase = true)
            matchesLang && matchesSearch
        }.sortedByDescending { it.id in readyVoiceIds }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDismiss) { Text("Fechar") }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar voz neural ou idioma...", maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                langFilters.take(10).forEach { (code, label) ->
                    FilterChip(
                        selected = selectedLangFilter == code,
                        onClick = { selectedLangFilter = code },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { preset ->
                    val isSelected = preset.id == selectedVoiceId
                    val isReady = preset.id in readyVoiceIds
                    Surface(
                        color = if (isSelected) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) theme.primary else theme.glassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectVoice(preset.id)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${preset.displayName} (${preset.gender})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSelected) theme.onPrimaryContainer else theme.onSurface
                                )
                                Text(
                                    text = "${preset.languageLabelPt} • ${if (isReady) "Pronta offline" else "Requer download em Neural"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isReady) {
                                    IconButton(
                                        onClick = { onPreviewVoice(preset.id, preset.displayName) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = "Testar ${preset.displayName}",
                                            tint = theme.primary,
                                            modifier = Modifier.size(scaledIconSize(20.dp))
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selecionada",
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(20.dp))
                                    )
                                }
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(14.dp)) }
            }
        }
    }
}

@Composable
fun TranslationVoiceSelectorSection(
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    actions: TranslationVoiceActions,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    var showMsPicker by remember { mutableStateOf(false) }
    var showNeuralPicker by remember { mutableStateOf(false) }
    var showAndroidPicker by remember { mutableStateOf(false) }
    var showMsDialoguePicker by remember { mutableStateOf(false) }
    var showNeuralDialoguePicker by remember { mutableStateOf(false) }
    var showAndroidDialoguePicker by remember { mutableStateOf(false) }

    val isNeuralMode = preferences.ttsNeuralOfflineEnabled
    val isMsOnlineMode = !isNeuralMode && preferences.ttsUseMicrosoftOnline

    val openPickerForCurrentEngine: () -> Unit = {
        when {
            isNeuralMode -> showNeuralPicker = true
            isMsOnlineMode -> showMsPicker = true
            else -> showAndroidPicker = true
        }
    }

    val openDialoguePickerForCurrentEngine: () -> Unit = {
        when {
            isNeuralMode -> showNeuralDialoguePicker = true
            isMsOnlineMode -> showMsDialoguePicker = true
            else -> showAndroidDialoguePicker = true
        }
    }

    val engineLabel = when {
        isNeuralMode -> "Neural Offline"
        isMsOnlineMode -> "Rust / Microsoft"
        else -> "Sistema Android"
    }

    val chosenVoiceSummary = when {
        isNeuralMode -> {
            val id = preferences.translatedNeuralVoiceId
            val preset = id.takeIf { it.isNotBlank() }?.let { OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(it) }
            preset?.let { "${it.displayName} (${it.gender}) • ${it.languageLabelPt}" }
                ?: id.takeIf { it.isNotBlank() }
                ?: "Mesma da narração principal — toque para escolher"
        }
        isMsOnlineMode -> {
            val sn = preferences.translatedMsVoiceShortName
            val voice = sn.takeIf { it.isNotBlank() }?.let { target ->
                audioState.availableMsVoices.firstOrNull { it.shortName == target }
            }
            voice?.let { "${it.displayName} (${it.gender}) • ${it.languageLabelPt}" }
                ?: sn.takeIf { it.isNotBlank() }
                ?: "Mesma da narração principal — toque para escolher"
        }
        else -> {
            val vn = preferences.translatedAndroidVoiceName
            val voice = vn.takeIf { it.isNotBlank() }?.let { target ->
                audioState.availableVoices.firstOrNull { it.name == target }
            }
            voice?.let { "${it.localeLabel} • ${it.name}" }
                ?: vn.takeIf { it.isNotBlank() }
                ?: "Mesma da narração principal — toque para escolher"
        }
    }

    val chosenDialogueVoiceSummary = when {
        isNeuralMode -> {
            val id = preferences.translatedNeuralDialogueVoiceId
            val preset = id.takeIf { it.isNotBlank() }?.let { OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy(it) }
            preset?.let { "${it.displayName} (${it.gender}) • ${it.languageLabelPt}" }
                ?: id.takeIf { it.isNotBlank() }
                ?: "Automática em ${preferences.translationTargetLang} — toque para escolher"
        }
        isMsOnlineMode -> {
            val sn = preferences.translatedMsDialogueVoiceShortName
            val voice = sn.takeIf { it.isNotBlank() }?.let { target ->
                audioState.availableMsVoices.firstOrNull { it.shortName == target }
            }
            voice?.let { "${it.displayName} (${it.gender}) • ${it.languageLabelPt}" }
                ?: sn.takeIf { it.isNotBlank() }
                ?: "Automática em ${preferences.translationTargetLang} — toque para escolher"
        }
        else -> {
            val vn = preferences.translatedAndroidDialogueVoiceName
            val voice = vn.takeIf { it.isNotBlank() }?.let { target ->
                audioState.availableVoices.firstOrNull { it.name == target }
            }
            voice?.let { "${it.localeLabel} • ${it.name}" }
                ?: vn.takeIf { it.isNotBlank() }
                ?: "Automática / Diálogo padrão — toque para escolher"
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(scaledIconSize(18.dp))
            )
            Text(
                text = "Voz da tradução no Bilíngue",
                style = MaterialTheme.typography.labelLarge,
                color = theme.onSurface
            )
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = preferences.bilingualAutoVoice,
                onClick = { actions.onAutoVoiceChange(true) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                modifier = Modifier.testTag("${tagPrefix}_auto")
            ) {
                Text("Automática", maxLines = 1)
            }
            SegmentedButton(
                selected = !preferences.bilingualAutoVoice,
                onClick = {
                    actions.onAutoVoiceChange(false)
                    val hasManualVoice = when {
                        isNeuralMode -> preferences.translatedNeuralVoiceId.isNotBlank()
                        isMsOnlineMode -> preferences.translatedMsVoiceShortName.isNotBlank()
                        else -> preferences.translatedAndroidVoiceName.isNotBlank()
                    }
                    if (!hasManualVoice) {
                        openPickerForCurrentEngine()
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                modifier = Modifier.testTag("${tagPrefix}_manual")
            ) {
                Text("Escolher voz", maxLines = 1)
            }
        }

        if (preferences.bilingualAutoVoice) {
            Text(
                text = if (preferences.translatedDialogueVoiceEnabled) {
                    "No modo Bilíngue, escolhe automaticamente vozes de narração e diálogo em ${preferences.translationTargetLang} (ou usa a voz atual se for multilíngue). No modo Apenas Tradução, o app usa suas vozes normais."
                } else {
                    "No modo Bilíngue, escolhe automaticamente uma voz em ${preferences.translationTargetLang} (ou usa a voz atual se for multilíngue). No modo Apenas Tradução, o app usa suas vozes normais."
                },
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurfaceVariant
            )
            Surface(
                color = theme.glassSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, theme.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { actions.onDialogueVoiceEnabledChange(!preferences.translatedDialogueVoiceEnabled) }
                    .testTag("${tagPrefix}_dialogue_switch_auto")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Voz separada para Diálogos",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = theme.onSurface
                        )
                        Text(
                            text = "Usa 2ª voz nas falas traduzidas do modo Bilíngue",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.translatedDialogueVoiceEnabled,
                        onCheckedChange = actions.onDialogueVoiceEnabledChange
                    )
                }
            }
        } else {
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
                    Text(
                        text = "Narração traduzida no Bilíngue ($engineLabel)",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.primary
                    )
                    Text(
                        text = chosenVoiceSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = openPickerForCurrentEngine,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("${tagPrefix}_pick_btn")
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
                            onClick = actions.onPreviewTranslationVoice,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("${tagPrefix}_preview_btn")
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

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { actions.onDialogueVoiceEnabledChange(!preferences.translatedDialogueVoiceEnabled) }
                            .padding(vertical = 2.dp)
                            .testTag("${tagPrefix}_dialogue_switch"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Voz separada para Diálogos",
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.onSurface
                            )
                            Text(
                                text = "2ª voz para falas traduzidas no modo Bilíngue",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.translatedDialogueVoiceEnabled,
                            onCheckedChange = actions.onDialogueVoiceEnabledChange
                        )
                    }

                    if (preferences.translatedDialogueVoiceEnabled) {
                        Text(
                            text = "Diálogos no Bilíngue ($engineLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.primary
                        )
                        Text(
                            text = chosenDialogueVoiceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = openDialoguePickerForCurrentEngine,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("${tagPrefix}_pick_dialogue_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(scaledIconSize(16.dp))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Voz Diálogos...", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = actions.onPreviewTranslationDialogueVoice,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("${tagPrefix}_preview_dialogue_btn")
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
        }
    }

    if (showMsPicker) {
        MsVoicePickerBottomSheet(
            title = "Narração no Bilíngue (Rust Native)",
            voices = audioState.availableMsVoices,
            selectedShortName = preferences.translatedMsVoiceShortName.ifBlank { preferences.msNarrationVoiceShortName },
            isLoading = audioState.isMsVoicesLoading,
            onRefreshVoices = actions.onRefreshMsVoices,
            onPreviewVoice = { voice -> actions.onPreviewMsVoice(voice.shortName, voice.displayName) },
            onSelectVoice = { voice -> actions.onSelectMsVoice(voice.shortName) },
            onDismiss = { showMsPicker = false }
        )
    }

    if (showNeuralPicker) {
        NeuralTranslationVoicePickerBottomSheet(
            title = "Narração no Bilíngue (Neural Offline)",
            selectedVoiceId = preferences.translatedNeuralVoiceId.ifBlank { preferences.ttsNeuralVoiceId },
            readyVoiceIds = actions.readyNeuralVoiceIds,
            onPreviewVoice = actions.onPreviewNeuralVoice,
            onSelectVoice = actions.onSelectNeuralVoice,
            onDismiss = { showNeuralPicker = false }
        )
    }

    if (showAndroidPicker) {
        AndroidVoicePickerBottomSheet(
            title = "Narração no Bilíngue (Android)",
            voices = audioState.availableVoices,
            selectedVoiceName = preferences.translatedAndroidVoiceName.ifBlank {
                preferences.ttsVoiceName ?: audioState.activeVoiceName.orEmpty()
            },
            onSelectVoice = { voice -> actions.onSelectAndroidVoice(voice.name) },
            onDismiss = { showAndroidPicker = false }
        )
    }

    if (showMsDialoguePicker) {
        MsVoicePickerBottomSheet(
            title = "Diálogos no Bilíngue (Rust Native)",
            voices = audioState.availableMsVoices,
            selectedShortName = preferences.translatedMsDialogueVoiceShortName.ifBlank { preferences.msDialogueVoiceShortName },
            isLoading = audioState.isMsVoicesLoading,
            onRefreshVoices = actions.onRefreshMsVoices,
            onPreviewVoice = { voice -> actions.onPreviewMsVoice(voice.shortName, voice.displayName) },
            onSelectVoice = { voice -> actions.onSelectMsDialogueVoice(voice.shortName) },
            onDismiss = { showMsDialoguePicker = false }
        )
    }

    if (showNeuralDialoguePicker) {
        NeuralTranslationVoicePickerBottomSheet(
            title = "Diálogos no Bilíngue (Neural Offline)",
            selectedVoiceId = preferences.translatedNeuralDialogueVoiceId.ifBlank {
                preferences.ttsNeuralDialogueVoiceId ?: preferences.ttsNeuralVoiceId
            },
            readyVoiceIds = actions.readyNeuralVoiceIds,
            onPreviewVoice = actions.onPreviewNeuralVoice,
            onSelectVoice = actions.onSelectNeuralDialogueVoice,
            onDismiss = { showNeuralDialoguePicker = false }
        )
    }

    if (showAndroidDialoguePicker) {
        AndroidVoicePickerBottomSheet(
            title = "Diálogos no Bilíngue (Android)",
            voices = audioState.availableVoices,
            selectedVoiceName = preferences.translatedAndroidDialogueVoiceName.ifBlank {
                preferences.androidDialogueVoiceName ?: preferences.ttsVoiceName ?: audioState.activeVoiceName.orEmpty()
            },
            onSelectVoice = { voice -> actions.onSelectAndroidDialogueVoice(voice.name) },
            onDismiss = { showAndroidDialoguePicker = false }
        )
    }
}

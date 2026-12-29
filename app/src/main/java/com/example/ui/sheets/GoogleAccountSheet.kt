package com.example.ui.sheets

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ReaderPreferences
import com.example.ui.theme.LocalReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoogleAccountSheet(
    displayName: String?,
    userEmail: String?,
    photoUrl: String?,
    booksCount: Int,
    highlightsCount: Int,
    preferences: ReaderPreferences,
    isSyncing: Boolean,
    isDeletingAccount: Boolean = false,
    cloudSyncError: String?,
    onSyncNow: () -> Unit,
    onOpenCloudSettings: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit = {},
    onOpenWebDavSync: () -> Unit = {},
    onExportJsonBackup: () -> Unit = {},
    onImportJsonBackup: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showConfirmDelete by remember { mutableStateOf(false) }

    val resolvedName = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: "Conta Google"
    val resolvedEmail = userEmail?.trim()?.takeIf { it.isNotEmpty() } ?: "Sincronização na nuvem"
    val initialChar = (displayName?.trim()?.firstOrNull() ?: userEmail?.trim()?.firstOrNull() ?: 'G')
        .uppercaseChar()
        .toString()

    val syncItems = listOf(
        "Livros" to preferences.cloudSyncBooksEnabled,
        "Progresso" to preferences.cloudSyncProgressEnabled,
        "Destaques" to preferences.cloudSyncHighlightsEnabled,
        "Histórico" to preferences.cloudSyncHistoryEnabled
    )
    val anySyncEnabled = syncItems.any { it.second }
    val hasError = !cloudSyncError.isNullOrBlank()

    val avatarBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = photoUrl) {
        value = if (photoUrl.isNullOrBlank()) {
            null
        } else {
            loadAccountAvatarBitmap(photoUrl)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.surface,
        contentColor = theme.onSurface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(theme.onSurfaceVariant.copy(alpha = 0.35f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Profile Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier.size(60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(theme.primaryContainer)
                            .border(
                                BorderStroke(1.5.dp, theme.primary.copy(alpha = 0.45f)),
                                CircleShape
                            )
                            .semantics {
                                contentDescription = "Foto de perfil de $resolvedName"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap!!,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = initialChar,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = theme.onPrimaryContainer
                            )
                        }
                    }

                    Surface(
                        color = when {
                            hasError -> MaterialTheme.colorScheme.error
                            anySyncEnabled -> theme.primary
                            else -> theme.surfaceVariant
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, theme.surface),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                hasError -> Icons.Rounded.SyncProblem
                                anySyncEnabled -> Icons.Rounded.CloudDone
                                else -> Icons.Rounded.CloudOff
                            },
                            contentDescription = null,
                            tint = when {
                                hasError -> MaterialTheme.colorScheme.onError
                                anySyncEnabled -> theme.onPrimary
                                else -> theme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(3.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = resolvedName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = resolvedEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        color = when {
                            hasError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            anySyncEnabled -> theme.primaryContainer.copy(alpha = 0.72f)
                            else -> theme.surfaceVariant.copy(alpha = 0.72f)
                        },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    hasError -> Icons.Rounded.SyncProblem
                                    anySyncEnabled -> Icons.Rounded.CloudDone
                                    else -> Icons.Rounded.CloudOff
                                },
                                contentDescription = null,
                                tint = when {
                                    hasError -> MaterialTheme.colorScheme.onErrorContainer
                                    anySyncEnabled -> theme.onPrimaryContainer
                                    else -> theme.onSurfaceVariant
                                },
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = when {
                                    isSyncing -> "Sincronizando..."
                                    hasError -> "Atenção na nuvem"
                                    anySyncEnabled -> "Sincronização ativa"
                                    else -> "Sincronização pausada"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = when {
                                    hasError -> MaterialTheme.colorScheme.onErrorContainer
                                    anySyncEnabled -> theme.onPrimaryContainer
                                    else -> theme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (hasError) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = cloudSyncError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Library summary + enabled sync categories
            Surface(
                color = theme.glassSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, theme.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "$booksCount",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = theme.onSurface
                                )
                                Text(
                                    text = if (booksCount == 1) "livro" else "livros",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(32.dp)
                                .background(theme.glassBorder)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdded,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "$highlightsCount",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = theme.onSurface
                                )
                                Text(
                                    text = if (highlightsCount == 1) "destaque" else "destaques",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = theme.glassBorder)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        syncItems.forEach { (label, enabled) ->
                            Surface(
                                color = if (enabled) {
                                    theme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    theme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (enabled) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.CloudOff
                                        },
                                        contentDescription = null,
                                        tint = if (enabled) theme.primary else theme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = if (enabled) theme.onSurface else theme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Primary action: Sync now
            Button(
                onClick = onSyncNow,
                enabled = !isSyncing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.primary,
                    contentColor = theme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("account_sheet_sync_now_btn")
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        color = theme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Sincronizando...",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sincronizar agora",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            // Secondary actions: Settings + Sign out
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenCloudSettings()
                    },
                    enabled = !isDeletingAccount,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp)
                        .testTag("account_sheet_settings_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = theme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Definições",
                        color = theme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOut()
                    },
                    enabled = !isDeletingAccount,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .height(48.dp)
                        .testTag("account_sheet_sign_out_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        tint = theme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Sair",
                        color = theme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Account deletion action (always accessible from profile sheet)
            TextButton(
                onClick = { showConfirmDelete = true },
                enabled = !isDeletingAccount && !isSyncing,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("account_sheet_delete_account_btn")
            ) {
                if (isDeletingAccount) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.error,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "A eliminar conta...",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Eliminar conta Google",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
            }

            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Alternativa sem Google",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenWebDavSync()
                    },
                    enabled = !isDeletingAccount,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_sheet_webdav_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sincronizar via WebDAV (Koofr/Nextcloud)",
                        color = theme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExportJsonBackup()
                        },
                        enabled = !isDeletingAccount,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("account_sheet_export_json_btn")
                    ) {
                        Text(
                            text = "Exportar JSON",
                            color = theme.onSurface,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onImportJsonBackup()
                        },
                        enabled = !isDeletingAccount,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("account_sheet_import_json_btn")
                    ) {
                        Text(
                            text = "Importar JSON",
                            color = theme.onSurface,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("Eliminar conta Google?") },
            text = {
                Text(
                    "Esta ação elimina a sua conta associada ao app e remove os dados sincronizados na nuvem quando a ligação estiver disponível. Os livros guardados localmente neste aparelho permanecem intactos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDelete = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("account_sheet_confirm_delete_btn")
                ) {
                    Text("Eliminar conta")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

private suspend fun loadAccountAvatarBitmap(photoUrl: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        if (!photoUrl.startsWith("https://", ignoreCase = true) &&
            !photoUrl.startsWith("http://", ignoreCase = true)
        ) {
            return@withContext null
        }
        runCatching {
            val connection = (URL(photoUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                doInput = true
                instanceFollowRedirects = true
            }
            try {
                connection.connect()
                if (connection.responseCode !in 200..299) return@runCatching null
                connection.inputStream.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

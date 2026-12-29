package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.WebDavConfig
import com.example.data.remote.WebDavUiState
import com.example.ui.theme.LocalReaderTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebDavSyncDialog(
    state: WebDavUiState,
    onSaveAndSync: (serverUrl: String, username: String, password: String, fileName: String) -> Unit,
    onTestConnection: (serverUrl: String, username: String, password: String, fileName: String) -> Unit,
    onClearConfig: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var serverUrl by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var username by remember(state.username) { mutableStateOf(state.username) }
    var password by remember(state.configured) { mutableStateOf("") }
    var fileName by remember(state.remoteFileName) {
        mutableStateOf(state.remoteFileName.ifBlank { WebDavConfig.DEFAULT_FILE_NAME })
    }
    var showPassword by remember { mutableStateOf(false) }

    val canSubmit = serverUrl.isNotBlank() &&
        username.isNotBlank() &&
        (password.isNotBlank() || state.configured) &&
        !state.isSyncing

    val lastSyncLabel = remember(state.lastSyncAtMillis) {
        state.lastSyncAtMillis?.let { millis ->
            val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            fmt.format(Date(millis))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Sincronização WebDAV",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sincronize progresso, destaques, marcadores, histórico e metas sem precisar do Google. Funciona com Koofr, Nextcloud, pCloud, InfiniCLOUD, ownCloud ou servidor próprio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant
                )

                if (lastSyncLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = theme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Última sincronização: $lastSyncLabel",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = theme.onSurface
                            )
                        }
                    }
                }

                if (!state.lastError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                } else if (!state.lastSuccessMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = theme.primary.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.lastSuccessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurface
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("URL do servidor WebDAV") },
                    placeholder = { Text("https://app.koofr.net/dav/Koofr") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_url_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Utilizador / e-mail") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_username_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            if (state.configured) "Palavra-passe (deixe vazio p/ manter)" else "Palavra-passe / app password"
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Ocultar palavra-passe" else "Mostrar palavra-passe"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_password_input")
                )

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Nome do ficheiro") },
                    placeholder = { Text(WebDavConfig.DEFAULT_FILE_NAME) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_filename_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onTestConnection(serverUrl, username, password, fileName) },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("webdav_test_button")
                    ) {
                        Text("Testar")
                    }
                    if (state.configured) {
                        OutlinedButton(
                            onClick = onClearConfig,
                            enabled = !state.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("webdav_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Remover")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveAndSync(serverUrl, username, password, fileName) },
                enabled = canSubmit,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("webdav_save_sync_button")
            ) {
                if (state.isSyncing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("A sincronizar...")
                } else {
                    Text("Guardar e sincronizar")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("webdav_close_button")
            ) {
                Text("Fechar")
            }
        }
    )
}

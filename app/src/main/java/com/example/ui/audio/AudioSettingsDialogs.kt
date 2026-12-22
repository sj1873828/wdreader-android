package com.example.ui.audio

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.audio.AudioExportHelper
import com.example.data.model.AppSettings
import com.example.data.model.AudioExportFormat
import com.example.data.model.ExportedAudioItem
import com.example.data.tts.TtsTextProcessor
import java.io.File

enum class AudioExportScope(val label: String) {
    CURRENT_PAGE("Página actual"),
    CURRENT_CHAPTER("Capítulo actual"),
    FULL_BOOK("Libro completo"),
}

@Composable
fun AudioRecordingsSettingsDialog(
    settings: AppSettings,
    exportedAudios: List<ExportedAudioItem>,
    onSelectDefaultFormat: (AudioExportFormat) -> Unit,
    onSelectCustomDirectory: (String?) -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    onDeleteAudio: (ExportedAudioItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val dirPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            onSelectCustomDirectory(uri.toString())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Grabaciones Audio",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Formato de exportación predeterminado",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioExportFormat.entries.forEach { format ->
                        val selected = settings.defaultAudioFormat == format
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectDefaultFormat(format) }
                                .testTag("audio_format_card_${format.extension}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectDefaultFormat(format) },
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = format.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = format.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Carpeta de salida
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Carpeta de destino",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = settings.customAudioDirUri ?: "Interna (filesDir/audio_exports)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { dirPickerLauncher.launch(null) },
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Elegir carpeta")
                        }
                        if (settings.customAudioDirUri != null) {
                            TextButton(onClick = { onSelectCustomDirectory(null) }) {
                                Text("Predeterminada")
                            }
                        }
                    }
                }

                // Sincronización WebDAV automática a audios/[libro]/
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Sincronizar automáticamente al exportar audio",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Sube a WebDAV en audios/[libro]/",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.autoSyncAudioWebDav,
                        onCheckedChange = onAutoSyncChange,
                        modifier = Modifier.testTag("audio_auto_sync_switch"),
                    )
                }

                HorizontalDivider()

                Text(
                    text = "Audios exportados (${exportedAudios.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )

                if (exportedAudios.isEmpty()) {
                    Text(
                        text = "Aún no hay grabaciones exportadas. Usa \"Convertir a audio\" desde un libro o el lector.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exportedAudios.forEach { audio ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AudioFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${audio.title}.${audio.format.extension}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val durationSec = (audio.durationMs / 1000L).toInt()
                                        val sizeKb = (audio.fileSizeBytes / 1024L).coerceAtLeast(1L)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = "${TtsTextProcessor.formatDurationClock(durationSec)} · ${sizeKb} KB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (!audio.remoteSyncedPath.isNullOrBlank()) {
                                                Icon(
                                                    imageVector = Icons.Default.CloudDone,
                                                    contentDescription = "Subido a WebDAV",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            openAudioExternal(context, audio)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Reproducir audio",
                                        )
                                    }
                                    IconButton(onClick = { onDeleteAudio(audio) }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Eliminar audio",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportAudioDialog(
    initialTitle: String,
    defaultFormat: AudioExportFormat,
    showScopeSelector: Boolean,
    availableScopes: List<AudioExportScope>,
    defaultScope: AudioExportScope = AudioExportScope.FULL_BOOK,
    isRelato: Boolean = false,
    onConfirm: (title: String, format: AudioExportFormat, scope: AudioExportScope) -> Unit,
    onDismiss: () -> Unit,
) {
    val cleanInitial = remember(initialTitle) {
        AudioExportHelper.sanitizeFileName(initialTitle, maxLen = 50)
    }
    var fileName by remember(cleanInitial) { mutableStateOf(cleanInitial) }
    var selectedFormat by remember(defaultFormat) { mutableStateOf(defaultFormat) }
    var selectedScope by remember(availableScopes, defaultScope) {
        mutableStateOf(
            if (defaultScope in availableScopes) defaultScope
            else availableScopes.firstOrNull() ?: defaultScope,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar / Grabar a audio") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it.take(50) },
                    label = { Text("Nombre del archivo") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_audio_filename_input"),
                )

                if (showScopeSelector && availableScopes.size > 1) {
                    Text(
                        text = "Qué convertir",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        availableScopes.forEach { scope ->
                            val scopeLabel = if (scope == AudioExportScope.FULL_BOOK && isRelato) {
                                "Relato completo"
                            } else {
                                scope.label
                            }
                            FilterChip(
                                selected = selectedScope == scope,
                                onClick = { selectedScope = scope },
                                label = { Text(scopeLabel) },
                                modifier = Modifier.testTag("export_scope_${scope.name.lowercase()}"),
                            )
                        }
                    }
                }

                Text(
                    text = "Formato de salida",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AudioExportFormat.entries.forEach { fmt ->
                        val isSelected = selectedFormat == fmt
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedFormat = fmt }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedFormat = fmt },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = fmt.label,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sanitized = AudioExportHelper.sanitizeFileName(fileName, maxLen = 50)
                    onConfirm(sanitized, selectedFormat, selectedScope)
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("confirm_export_audio_button"),
            ) {
                Text("Convertir a audio")
            }
        },
    )
}

private fun openAudioExternal(context: android.content.Context, audio: ExportedAudioItem) {
    runCatching {
        val uri = when {
            !audio.fileUri.isNullOrBlank() -> Uri.parse(audio.fileUri)
            !audio.filePath.isNullOrBlank() -> {
                val file = File(audio.filePath)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
            else -> return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, audio.format.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Reproducir audio"))
    }
}

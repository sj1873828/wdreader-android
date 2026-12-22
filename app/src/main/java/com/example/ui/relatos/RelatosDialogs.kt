package com.example.ui.relatos

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.markdown.MarkdownParser
import com.example.data.model.RelatoFolder
import com.example.data.model.WebClipOptions
import com.example.data.model.WebClipUiState

@Composable
fun CreateRelatoDialog(
    initialTitle: String,
    initialContent: String,
    existingFileName: String?,
    folders: List<RelatoFolder> = emptyList(),
    initialFolderPath: String = "",
    onCreateFolder: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onSaveMarkdown: (title: String, markdownContent: String, existingFileName: String?, folderPath: String) -> Unit,
    onOpenWebClipper: () -> Unit,
) {
    var title by rememberSaveable(initialTitle, existingFileName) { mutableStateOf(initialTitle) }
    var body by rememberSaveable(initialContent, existingFileName) { mutableStateOf(initialContent) }
    var selectedFolderPath by rememberSaveable(initialFolderPath, existingFileName) { mutableStateOf(initialFolderPath) }
    var showNewFolderPrompt by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("create_relato_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (existingFileName == null) "Nuevo relato (Markdown)" else "Editar relato",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del relato") },
                    placeholder = { Text("Ej. La última señal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("relato_title_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Contenido (se guardará en .md)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                val clip = clipboard.getText()?.text
                                if (!clip.isNullOrBlank()) {
                                    body = if (body.isBlank()) clip else "$body\n\n$clip"
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pegar")
                        }
                        TextButton(onClick = onOpenWebClipper) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Desde URL")
                        }
                    }
                }

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    placeholder = { Text("Pega o escribe aquí tu relato en texto plano o Markdown...") },
                    minLines = 8,
                    maxLines = 14,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp, max = 340.dp)
                        .testTag("relato_body_textarea"),
                )

                if (existingFileName == null) {
                    RelatoFolderSelectorRow(
                        folders = folders,
                        selectedFolderPath = selectedFolderPath,
                        onSelectFolder = { selectedFolderPath = it },
                        onRequestNewFolder = { showNewFolderPrompt = true },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val trimmedBody = body.trim()
                            if (trimmedBody.isNotEmpty()) {
                                val cleanTitle = title.trim().ifBlank {
                                    MarkdownParser.extractTitleOrNull(trimmedBody) ?: "Relato"
                                }
                                val finalMd = if (existingFileName == null &&
                                    !trimmedBody.startsWith("# ") &&
                                    !trimmedBody.startsWith("---")
                                ) {
                                    "# $cleanTitle\n\n$trimmedBody\n"
                                } else {
                                    trimmedBody
                                }
                                onSaveMarkdown(cleanTitle, finalMd, existingFileName, selectedFolderPath)
                            }
                        },
                        enabled = body.isNotBlank(),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("relato_save_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Guardar .md")
                    }
                }
            }
        }
    }

    if (showNewFolderPrompt) {
        NewRelatoFolderDialog(
            onDismiss = { showNewFolderPrompt = false },
            onCreate = { folderName ->
                onCreateFolder(folderName)
                selectedFolderPath = folderName.trim()
                showNewFolderPrompt = false
            },
        )
    }
}

@Composable
fun WebClipperDialog(
    state: WebClipUiState,
    folders: List<RelatoFolder> = emptyList(),
    onSelectFolder: (String) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onUrlChange: (String) -> Unit,
    onFetchUrl: () -> Unit,
    onToggleOption: (WebClipOptions) -> Unit,
    onSwitchPreview: (Boolean) -> Unit,
    onMarkdownEdit: (String) -> Unit,
    onSaveToRelatos: () -> Unit,
    onShareMarkdown: () -> Unit,
    onCopyMarkdown: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showNewFolderPrompt by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .testTag("web_clipper_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Importar artículo web",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Convierte la página a Markdown limpio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = state.urlInput,
                        onValueChange = onUrlChange,
                        label = { Text("URL de la página web") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_clip_url_input"),
                    )
                    Button(
                        onClick = onFetchUrl,
                        enabled = !state.isLoading && state.urlInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("web_clip_convert_button"),
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text("Convertir")
                        }
                    }
                }

                // Opciones estilo Markdownr (guardadas en DataStore)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.options.includeFrontMatter,
                        onClick = {
                            onToggleOption(
                                state.options.copy(includeFrontMatter = !state.options.includeFrontMatter),
                            )
                        },
                        label = { Text("Front matter") },
                    )
                    FilterChip(
                        selected = state.options.includeTitleHeading,
                        onClick = {
                            onToggleOption(
                                state.options.copy(includeTitleHeading = !state.options.includeTitleHeading),
                            )
                        },
                        label = { Text("Título") },
                    )
                    FilterChip(
                        selected = state.options.includeClippedFrom,
                        onClick = {
                            onToggleOption(
                                state.options.copy(includeClippedFrom = !state.options.includeClippedFrom),
                            )
                        },
                        label = { Text("Enlace origen") },
                    )
                    FilterChip(
                        selected = state.options.includeExcerpt,
                        onClick = {
                            onToggleOption(
                                state.options.copy(includeExcerpt = !state.options.includeExcerpt),
                            )
                        },
                        label = { Text("Extracto") },
                    )
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (state.editedMarkdown.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = state.showPreview,
                            onClick = { onSwitchPreview(true) },
                            label = { Text("Vista previa") },
                        )
                        FilterChip(
                            selected = !state.showPreview,
                            onClick = { onSwitchPreview(false) },
                            label = { Text("Markdown") },
                        )
                    }

                    if (state.showPreview) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                            ) {
                                MarkdownPreviewContent(markdown = state.editedMarkdown)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = state.editedMarkdown,
                            onValueChange = onMarkdownEdit,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            minLines = 8,
                            maxLines = 14,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp)
                                .testTag("web_clip_markdown_editor"),
                        )
                    }

                    HorizontalDivider()

                    RelatoFolderSelectorRow(
                        folders = folders,
                        selectedFolderPath = state.selectedFolderPath,
                        onSelectFolder = onSelectFolder,
                        onRequestNewFolder = { showNewFolderPrompt = true },
                    )

                    Button(
                        onClick = onSaveToRelatos,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("web_clip_save_relatos_button"),
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Guardar en Relatos (.md)")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onShareMarkdown,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("web_clip_share_button"),
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Compartir")
                        }
                        OutlinedButton(
                            onClick = onCopyMarkdown,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("web_clip_copy_button"),
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copiar")
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderPrompt) {
        NewRelatoFolderDialog(
            onDismiss = { showNewFolderPrompt = false },
            onCreate = { folderName ->
                onCreateFolder(folderName)
                onSelectFolder(folderName.trim())
                showNewFolderPrompt = false
            },
        )
    }
}

@Composable
fun RelatoFolderSelectorRow(
    folders: List<RelatoFolder>,
    selectedFolderPath: String,
    onSelectFolder: (String) -> Unit,
    onRequestNewFolder: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Carpeta de destino",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = selectedFolderPath.isBlank(),
                onClick = { onSelectFolder("") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text("Principal") },
                modifier = Modifier.testTag("relato_folder_pick_root"),
            )
            folders.forEach { folder ->
                FilterChip(
                    selected = selectedFolderPath.equals(folder.path, ignoreCase = true),
                    onClick = { onSelectFolder(folder.path) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(folder.name) },
                    modifier = Modifier.testTag("relato_folder_pick_${folder.path}"),
                )
            }
            OutlinedButton(
                onClick = onRequestNewFolder,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("relato_folder_pick_new"),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Carpeta", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun NewRelatoFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva carpeta en Relatos") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Nombre de la carpeta") },
                placeholder = { Text("Ej. Ciencia ficción") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_relato_folder_input"),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) onCreate(trimmed)
                },
                enabled = name.trim().isNotEmpty(),
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("confirm_new_relato_folder_button"),
            ) {
                Text("Crear")
            }
        },
    )
}

private val previewLinkedImageRegex = Regex("""\[!\[([^]]*)]\((<[^>]+>|(?:https?|file)://[^)\s]+)(?:\s+"[^"]*")?\)]\(([^)\s]+)\)""")
private val previewImageRegex = Regex("""!\[([^]]*)]\((<[^>]+>|(?:https?|file)://[^)\s]+)(?:\s+"[^"]*")?\)""")

@Composable
private fun MarkdownPreviewContent(markdown: String) {
    val (_, body) = remember(markdown) { MarkdownParser.splitFrontMatter(markdown) }
    val lines = remember(body) { body.lines() }
    var inCode = false
    val codeLines = mutableListOf<String>()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    inCode = false
                    val snapshot = codeLines.joinToString("\n")
                    codeLines.clear()
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = snapshot,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                } else {
                    inCode = true
                }
            } else if (inCode) {
                codeLines.add(rawLine)
            } else if (trimmed.isEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
            } else if (trimmed.startsWith("# ")) {
                Text(
                    text = MarkdownParser.cleanInlineMarkdown(trimmed.removePrefix("# ")),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            } else if (trimmed.startsWith("## ")) {
                Text(
                    text = MarkdownParser.cleanInlineMarkdown(trimmed.removePrefix("## ")),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            } else if (trimmed.startsWith("###")) {
                Text(
                    text = MarkdownParser.cleanInlineMarkdown(trimmed.dropWhile { it == '#' }.trim()),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            } else if (trimmed.startsWith(">")) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = MarkdownParser.cleanInlineMarkdown(trimmed.removePrefix(">").trim()),
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                Text(
                    text = "• ${MarkdownParser.cleanInlineMarkdown(trimmed.drop(2))}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                val matchedImages = remember(trimmed) {
                    val urls = mutableListOf<Pair<String, String>>()
                    val withoutLinked = previewLinkedImageRegex.replace(trimmed) { mr ->
                        urls.add(mr.groupValues[2] to mr.groupValues[1])
                        ""
                    }
                    val remainingText = previewImageRegex.replace(withoutLinked) { mr ->
                        urls.add(mr.groupValues[2] to mr.groupValues[1])
                        ""
                    }
                    urls to MarkdownParser.cleanInlineMarkdown(remainingText).trim()
                }
                val images = matchedImages.first
                val cleanText = matchedImages.second
                images.forEach { (url, alt) ->
                    AsyncImage(
                        model = url,
                        contentDescription = alt.ifBlank { "Imagen del artículo" },
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp, max = 240.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                }
                if (cleanText.isNotEmpty()) {
                    Text(
                        text = cleanText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}


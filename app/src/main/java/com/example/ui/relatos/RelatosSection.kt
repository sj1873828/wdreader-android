package com.example.ui.relatos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.RelatoFolder
import com.example.data.model.RelatoItem
import com.example.data.model.RelatoSearchHistoryItem
import com.example.data.model.RelatoSearchHit
import kotlin.math.roundToInt

@Composable
fun RelatosSectionContent(
    relatos: List<RelatoItem>,
    folders: List<RelatoFolder>,
    selectedFolderPath: String?,
    searchHistory: List<RelatoSearchHistoryItem>,
    searchResults: List<RelatoSearchHit>?,
    activeSearchQuery: String,
    isSearchingRelatos: Boolean,
    bottomPadding: Dp,
    onSelectFolder: (String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onPerformRecursiveSearch: (String) -> Unit,
    onOpenCachedSearch: (RelatoSearchHistoryItem) -> Unit,
    onClearSearchResults: () -> Unit,
    onDeleteSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onOpenRelatoByFileName: (String) -> Unit,
    onCreateRelato: () -> Unit,
    onImportFromUrl: () -> Unit,
    onOpenRelato: (RelatoItem) -> Unit,
    onEditRelato: (RelatoItem) -> Unit,
    onMoveRelatoToFolder: (RelatoItem) -> Unit,
    onToggleRelatoHidden: (RelatoItem) -> Unit,
    onShareRelato: (RelatoItem) -> Unit,
    onDeleteRelato: (RelatoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var recursiveQueryInput by rememberSaveable(activeSearchQuery) {
        mutableStateOf(activeSearchQuery)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cabecera + botones rápidos
        item(key = "relatos_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Relatos (${relatos.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = { showNewFolderDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("relatos_new_folder_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = "Nueva carpeta en Relatos",
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onImportFromUrl,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("relatos_import_url_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Importar URL web a Markdown",
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onCreateRelato,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("relatos_add_plus_icon"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Nuevo relato en Markdown",
                        )
                    }
                }
            }
        }

        // Filtro de carpetas (Todas / Principal / Subcarpetas)
        item(key = "relatos_folders_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = selectedFolderPath == null,
                    onClick = { onSelectFolder(null) },
                    label = { Text("Todas") },
                    modifier = Modifier.testTag("relato_folder_chip_all"),
                )
                FilterChip(
                    selected = selectedFolderPath == "",
                    onClick = { onSelectFolder("") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("Principal") },
                    modifier = Modifier.testTag("relato_folder_chip_root"),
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
                        label = { Text("${folder.name} (${folder.count})") },
                        modifier = Modifier.testTag("relato_folder_chip_${folder.path}"),
                    )
                }
            }
        }

        // Búsqueda recursiva de texto completo en todos los relatos + historial guardado
        item(key = "relatos_recursive_search") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = recursiveQueryInput,
                            onValueChange = { recursiveQueryInput = it },
                            placeholder = {
                                Text(
                                    text = "Buscar texto dentro de todos los relatos...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (recursiveQueryInput.isNotEmpty() || searchResults != null) {
                                    IconButton(
                                        onClick = {
                                            recursiveQueryInput = ""
                                            onClearSearchResults()
                                        },
                                        modifier = Modifier.testTag("relatos_recursive_clear_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Limpiar búsqueda",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { onPerformRecursiveSearch(recursiveQueryInput) },
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("relatos_recursive_search_input"),
                        )
                        Button(
                            onClick = { onPerformRecursiveSearch(recursiveQueryInput) },
                            enabled = recursiveQueryInput.isNotBlank() && !isSearchingRelatos,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("relatos_recursive_search_button"),
                        ) {
                            Text("Buscar")
                        }
                    }

                    if (isSearchingRelatos) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    if (searchHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Búsquedas recientes",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = onClearSearchHistory,
                                modifier = Modifier.testTag("relatos_clear_history_button"),
                            ) {
                                Text("Limpiar", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            searchHistory.forEach { item ->
                                InputChip(
                                    selected = searchResults != null && activeSearchQuery == item.query,
                                    onClick = {
                                        recursiveQueryInput = item.query
                                        onOpenCachedSearch(item)
                                    },
                                    label = { Text("${item.query} (${item.hitCount})") },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { onDeleteSearchHistory(item.query) },
                                            modifier = Modifier.size(20.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Eliminar búsqueda del historial",
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("relato_history_chip_${item.query}"),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Vista de resultados recursivos (cuando hay una búsqueda activa o cargada del historial)
        if (searchResults != null) {
            item(key = "relatos_search_results_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Resultados para \"$activeSearchQuery\" (${searchResults.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            recursiveQueryInput = ""
                            onClearSearchResults()
                        },
                    ) {
                        Text("Ver todos")
                    }
                }
            }

            if (searchResults.isEmpty()) {
                item(key = "relatos_search_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No se encontraron coincidencias para \"$activeSearchQuery\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(
                    items = searchResults,
                    key = { "hit_${it.fileName}" },
                ) { hit ->
                    RelatoSearchHitCard(
                        hit = hit,
                        onClick = { onOpenRelatoByFileName(hit.fileName) },
                    )
                }
            }
        } else if (relatos.isEmpty()) {
            item(key = "relatos_empty_state") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Article,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(60.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (selectedFolderPath.isNullOrEmpty()) {
                            "Sin relatos todavía"
                        } else {
                            "Carpeta \"$selectedFolderPath\" vacía"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Pulsa + para pegar o escribir un relato en Markdown (.md), o comparte cualquier página web hacia esta app para convertirla automáticamente.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onCreateRelato,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("relatos_empty_add_button"),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pegar relato")
                        }
                        OutlinedButton(
                            onClick = onImportFromUrl,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("relatos_empty_url_button"),
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Desde web")
                        }
                    }
                }
            }
        } else {
            items(
                items = relatos,
                key = { it.fileName },
                contentType = { "relato_card" },
            ) { relato ->
                RelatoItemCard(
                    relato = relato,
                    onClick = { onOpenRelato(relato) },
                    onEdit = { onEditRelato(relato) },
                    onMoveToFolder = { onMoveRelatoToFolder(relato) },
                    onToggleHidden = { onToggleRelatoHidden(relato) },
                    onShare = { onShareRelato(relato) },
                    onDelete = { onDeleteRelato(relato) },
                )
            }
        }
    }

    if (showNewFolderDialog) {
        NewRelatoFolderDialog(
            onDismiss = { showNewFolderDialog = false },
            onCreate = { folderName ->
                onCreateFolder(folderName)
                showNewFolderDialog = false
            },
        )
    }
}

@Composable
private fun RelatoSearchHitCard(
    hit: RelatoSearchHit,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("relato_search_hit_${hit.fileName}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = hit.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = "${hit.matchCount} coinc.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                text = if (hit.folderPath.isBlank()) "Principal · ${hit.fileName}" else "${hit.folderPath} · ${hit.fileName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hit.snippet.isNotBlank()) {
                Text(
                    text = hit.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RelatoItemCard(
    relato: RelatoItem,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onMoveToFolder: () -> Unit,
    onToggleHidden: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val pct = (relato.progress * 100f).roundToInt().coerceIn(0, 100)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("relato_card_${relato.fileName}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Article,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = relato.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (relato.isHidden) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Oculto",
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = "Oculto",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    val metaLine = buildList {
                        if (relato.folderPath.isNotBlank()) add(relato.folderPath)
                        add(relato.fileName)
                        relato.author?.takeIf { it.isNotBlank() }?.let(::add)
                    }.joinToString(" · ")
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!relato.excerpt.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = relato.excerpt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (pct > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { relato.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("relato_edit_${relato.fileName}"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Editar Markdown",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onMoveToFolder,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("relato_move_${relato.fileName}"),
                ) {
                    Icon(
                        imageVector = Icons.Default.DriveFileMove,
                        contentDescription = "Mover a carpeta",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onToggleHidden,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("relato_hide_${relato.fileName}"),
                ) {
                    Icon(
                        imageVector = if (relato.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (relato.isHidden) "Mostrar relato" else "Ocultar relato",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Compartir Markdown",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Eliminar relato",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

package com.example.ui.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.audio.AudiobookPlaybackManager
import com.example.data.model.AudiobookGroup
import com.example.data.model.AudiobookPlaybackState
import com.example.data.model.BookFormat
import com.example.data.model.BookItem
import com.example.data.model.GlobalTtsPlaybackState
import com.example.data.model.RelatoFolder
import com.example.data.model.RelatoItem
import com.example.data.model.SharedIncomingPayload
import com.example.data.model.TtsActiveSessionState
import com.example.data.model.TtsEngineOption
import com.example.data.stats.ReadingStatsCalculator
import com.example.data.tts.TtsTextProcessor
import com.example.ui.audio.AudioExportScope
import com.example.ui.audio.AudioRecordingsSettingsDialog
import com.example.ui.audio.ExportAudioDialog
import com.example.ui.components.FullScreenCircularTimerOverlay
import com.example.ui.relatos.CreateRelatoDialog
import com.example.ui.relatos.RelatosSectionContent
import com.example.ui.relatos.WebClipperDialog
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LoraFontFamily
import java.io.File
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenBook: (BookItem) -> Unit,
    onOpenRelato: (RelatoItem) -> Unit,
    onOpenActiveTtsReader: (TtsActiveSessionState) -> Unit,
    onOpenTtsSettings: () -> Unit,
    onOpenAudiobook: (AudiobookGroup) -> Unit,
    onOpenReadingDiary: () -> Unit,
    sharedIncomingPayload: SharedIncomingPayload? = null,
    onConsumeSharedIncoming: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var topMenuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(sharedIncomingPayload?.id) {
        if (sharedIncomingPayload != null) {
            viewModel.handleSharedIncomingPayload(sharedIncomingPayload)
            onConsumeSharedIncoming()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importFileFromUri(uri)
    }

    val audiobookImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importAudiobooks(uris)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        if (uri != null) viewModel.exportBookToUri(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is LibraryEvent.OpenBook -> onOpenBook(event.book)
                is LibraryEvent.OpenRelato -> onOpenRelato(event.relato)
                is LibraryEvent.RequestExportUri -> exportLauncher.launch(event.book.fileName)
                is LibraryEvent.ShareMarkdownText -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        putExtra(Intent.EXTRA_TEXT, event.markdown)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Compartir Markdown"))
                }
                is LibraryEvent.CopyMarkdownText -> {
                    clipboardManager.setText(AnnotatedString(event.markdown))
                    snackbarHostState.showSnackbar("Markdown copiado al portapapeles")
                }
            }
        }
    }

    if (uiState.selectionMode) {
        BackHandler { viewModel.exitSelectionMode() }
    } else if (uiState.viewFilter != LibraryViewFilter.MAIN) {
        BackHandler { viewModel.switchView(LibraryViewFilter.MAIN) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
            ) {
                // Barra contextual cuando está activo el modo selección múltiple
                AnimatedVisibility(
                    visible = uiState.selectionMode,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                ) {
                    SelectionHeaderBar(
                        selectedCount = uiState.selectedFileNames.size,
                        onCancel = viewModel::exitSelectionMode,
                        onDelete = viewModel::deleteSelectedBooks,
                        onMoveToSaved = viewModel::moveSelectedToSaved,
                        showMoveToSaved = uiState.viewFilter == LibraryViewFilter.MAIN,
                    )
                }

                // Cabecera estilo iOS "LIBROS" + menú ⋮ arriba derecha
                if (!uiState.selectionMode) {
                    BooksEditorialHeader(
                        viewFilter = uiState.viewFilter,
                        isDark = uiState.settings.themeMode == AppThemeMode.DARK,
                        postersVisible = uiState.settings.postersVisible,
                        timerActive = uiState.globalPlaybackState.timerActive,
                        timerRemainingSeconds = uiState.globalPlaybackState.timerRemainingSeconds,
                        hasVaultPassword = uiState.settings.hasVaultPassword,
                        vaultUnlocked = uiState.vaultUnlocked,
                        menuExpanded = topMenuExpanded,
                        onOpenMenu = { topMenuExpanded = true },
                        onDismissMenu = { topMenuExpanded = false },
                        onSelectLightTheme = {
                            topMenuExpanded = false
                            viewModel.setThemeMode(AppThemeMode.LIGHT)
                        },
                        onSelectDarkTheme = {
                            topMenuExpanded = false
                            viewModel.setThemeMode(AppThemeMode.DARK)
                        },
                        onOpenWebDav = {
                            topMenuExpanded = false
                            viewModel.openWebDavDialog()
                        },
                        onOpenTtsEngine = {
                            topMenuExpanded = false
                            onOpenTtsSettings()
                        },
                        onOpenAudioSettings = {
                            topMenuExpanded = false
                            viewModel.openAudioSettingsDialog()
                        },
                        onOpenReadingDiary = {
                            topMenuExpanded = false
                            onOpenReadingDiary()
                        },
                        onOpenTimer = {
                            topMenuExpanded = false
                            viewModel.openTimerOverlay()
                        },
                        onOpenVault = {
                            topMenuExpanded = false
                            viewModel.openVaultDialog()
                        },
                        onLockVault = {
                            topMenuExpanded = false
                            viewModel.lockVault()
                        },
                        onSwitchFilter = { filter ->
                            topMenuExpanded = false
                            viewModel.switchView(filter)
                        },
                        onImportClick = {
                            topMenuExpanded = false
                            importLauncher.launch(arrayOf("*/*"))
                        },
                        onRefreshCovers = {
                            topMenuExpanded = false
                            viewModel.refreshCovers()
                        },
                        onTogglePosters = {
                            topMenuExpanded = false
                            viewModel.togglePostersVisible()
                        },
                        onEnterSelection = {
                            topMenuExpanded = false
                            viewModel.enterSelectionMode()
                        },
                    )
                }

                // Banner discreto de conversión a audio en segundo plano
                AnimatedVisibility(visible = uiState.audioExportState.isExporting) {
                    val exportState = uiState.audioExportState
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Convirtiendo: ${exportState.title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = exportState.statusMessage.ifBlank {
                                            "Bloque ${exportState.currentChunk} de ${exportState.totalChunks}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = viewModel::cancelAudioExport) {
                                    Text("Cancelar")
                                }
                            }
                            LinearProgressIndicator(
                                progress = { exportState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            )
                        }
                    }
                }

                // Indicador de sincronización sutil
                if (uiState.isSyncing) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                }

                // Buscador estilo píldora iOS
                IosSearchBar(
                    query = uiState.searchQuery,
                    placeholder = when (uiState.viewFilter) {
                        LibraryViewFilter.AUDIOBOOKS -> "Buscar audiolibros..."
                        LibraryViewFilter.RELATOS -> "Buscar relatos..."
                        else -> "Buscar en biblioteca..."
                    },
                    onQueryChange = viewModel::onSearchQueryChange,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )

                // Chips rápidos Biblioteca / Audiolibros / Relatos / Guardados (Relatos a la izquierda de Guardados)
                LibraryFilterRow(
                    currentFilter = uiState.viewFilter,
                    onSelectFilter = viewModel::switchView,
                    onSyncClick = { viewModel.syncWithWebDav(silent = false) },
                )

                val bottomPad = when {
                    uiState.audiobookPlaybackState.isActive && uiState.ttsSessionState.isActive -> 236.dp
                    uiState.audiobookPlaybackState.isActive || uiState.ttsSessionState.isActive -> 172.dp
                    else -> 104.dp
                }

                if (uiState.viewFilter == LibraryViewFilter.AUDIOBOOKS) {
                    AudiobooksSectionContent(
                        audiobooks = uiState.audiobooks,
                        audiobookPlaybackState = uiState.audiobookPlaybackState,
                        bottomPadding = bottomPad,
                        onOpenAudiobook = { group ->
                            ensureNotificationPermission()
                            viewModel.openAudiobook(group, autoPlay = false)
                            onOpenAudiobook(group)
                        },
                        onTogglePlayAudiobook = { group ->
                            ensureNotificationPermission()
                            viewModel.togglePlayAudiobook(group)
                        },
                        onImportAudiobooks = {
                            audiobookImportLauncher.launch(arrayOf("audio/*"))
                        },
                        onToggleHidden = viewModel::toggleAudiobookHidden,
                        onDeleteAudiobook = viewModel::deleteAudiobook,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else if (uiState.viewFilter == LibraryViewFilter.RELATOS) {
                    RelatosSectionContent(
                        relatos = uiState.relatos,
                        folders = uiState.relatoFolders,
                        selectedFolderPath = uiState.selectedRelatoFolderPath,
                        searchHistory = uiState.relatoSearchHistory,
                        searchResults = uiState.relatoSearchResults,
                        activeSearchQuery = uiState.activeRelatoSearchQuery,
                        isSearchingRelatos = uiState.isSearchingRelatos,
                        bottomPadding = bottomPad,
                        onSelectFolder = viewModel::selectRelatoFolderFilter,
                        onCreateFolder = viewModel::createRelatoFolder,
                        onPerformRecursiveSearch = viewModel::performRelatoRecursiveSearch,
                        onOpenCachedSearch = viewModel::openCachedRelatoSearch,
                        onClearSearchResults = viewModel::clearRelatoSearchResults,
                        onDeleteSearchHistory = viewModel::deleteRelatoSearchHistory,
                        onClearSearchHistory = viewModel::clearRelatoSearchHistory,
                        onOpenRelatoByFileName = viewModel::openRelatoByFileName,
                        onCreateRelato = { viewModel.openCreateRelatoDialog() },
                        onImportFromUrl = { viewModel.openWebClipperDialog() },
                        onOpenRelato = viewModel::openRelato,
                        onEditRelato = viewModel::openEditRelatoDialog,
                        onMoveRelatoToFolder = viewModel::requestMoveRelatoToFolder,
                        onToggleRelatoHidden = viewModel::toggleRelatoHidden,
                        onShareRelato = viewModel::shareRelato,
                        onDeleteRelato = viewModel::deleteRelato,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else if (uiState.sections.isEmpty() && !uiState.isSyncing) {
                    EmptyLibraryState(
                        errorMessage = uiState.errorMessage,
                        onConfigureWebDav = viewModel::openWebDavDialog,
                        onImportBook = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPad),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        items(
                            items = uiState.sections,
                            key = { it.id },
                            contentType = { "book_section" },
                        ) { section ->
                            BookSectionBlock(
                                section = section,
                                postersVisible = uiState.settings.postersVisible,
                                selectionMode = uiState.selectionMode,
                                selectedFileNames = uiState.selectedFileNames,
                                onBookVisible = viewModel::onBookVisibleForCover,
                                onBookClick = viewModel::onBookClick,
                                onBookLongPress = viewModel::onBookLongPress,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onDownloadBook = viewModel::requestDownloadToDevice,
                                onConvertToAudio = viewModel::requestConvertBookToAudio,
                                onMoveToSaved = viewModel::moveSingleToSaved,
                                onToggleHidden = viewModel::toggleBookHidden,
                                onDeleteBook = viewModel::deleteSingleBook,
                            )
                        }
                    }
                }
            }

            // Mini-player de audiolibro + Botón inferior flotante estilo píldora ("Añadir libros" / "Importar audio")
            if (!uiState.selectionMode) {
                val pillBg = if (uiState.settings.themeMode == AppThemeMode.DARK) {
                    Color.White
                } else {
                    Color(0xFF111113)
                }
                val pillFg = if (uiState.settings.themeMode == AppThemeMode.DARK) {
                    Color(0xFF111113)
                } else {
                    Color.White
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (uiState.ttsSessionState.isActive) {
                        TtsMiniPlayerBar(
                            ttsSession = uiState.ttsSessionState,
                            globalPlaybackState = uiState.globalPlaybackState,
                            onOpenReader = { onOpenActiveTtsReader(uiState.ttsSessionState) },
                            onTogglePlayPause = viewModel::toggleTtsMiniPlayerPlayPause,
                            onClose = viewModel::stopTtsMiniPlayer,
                        )
                    }
                    if (uiState.audiobookPlaybackState.isActive) {
                        AudiobookMiniPlayerBar(
                            playbackState = uiState.audiobookPlaybackState,
                            onOpenPlayer = {
                                val key = uiState.audiobookPlaybackState.audiobookKey
                                val matched = uiState.audiobooks.firstOrNull { it.key == key }
                                    ?: AudiobookGroup(
                                        key = key,
                                        title = uiState.audiobookPlaybackState.audiobookTitle,
                                        coverPath = uiState.audiobookPlaybackState.coverPath,
                                        episodes = uiState.audiobookPlaybackState.episodes,
                                    )
                                onOpenAudiobook(matched)
                            },
                            onTogglePlayPause = viewModel::toggleMiniPlayerPlayPause,
                            onClose = viewModel::stopMiniPlayer,
                        )
                    }

                    Button(
                        onClick = {
                            when (uiState.viewFilter) {
                                LibraryViewFilter.AUDIOBOOKS -> audiobookImportLauncher.launch(arrayOf("audio/*"))
                                LibraryViewFilter.RELATOS -> viewModel.openCreateRelatoDialog()
                                else -> importLauncher.launch(arrayOf("*/*"))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = pillBg,
                            contentColor = pillFg,
                        ),
                        shape = RoundedCornerShape(50),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("add_books_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (uiState.viewFilter) {
                                LibraryViewFilter.AUDIOBOOKS -> "Importar audio"
                                LibraryViewFilter.RELATOS -> "Nuevo relato"
                                else -> stringResource(R.string.action_add_books)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }

    if (uiState.showWebDavDialog) {
        WebDavSettingsSheet(
            currentConfig = uiState.settings.webDavConfig,
            isTesting = uiState.isTestingWebDav,
            testStatus = uiState.webDavTestStatus,
            onTestConnection = viewModel::testWebDavConnection,
            onSaveAndSync = viewModel::saveAndSyncWebDav,
            onDismiss = viewModel::dismissWebDavDialog,
        )
    }

    if (uiState.showAudioSettingsDialog) {
        AudioRecordingsSettingsDialog(
            settings = uiState.settings,
            exportedAudios = uiState.exportedAudios,
            onSelectDefaultFormat = viewModel::setDefaultAudioFormat,
            onSelectCustomDirectory = viewModel::setCustomAudioDirectory,
            onAutoSyncChange = viewModel::setAutoSyncAudioWebDav,
            onDeleteAudio = viewModel::deleteExportedAudio,
            onDismiss = viewModel::dismissAudioSettingsDialog,
        )
    }

    val exportTarget = uiState.exportTargetBook
    if (exportTarget != null) {
        ExportAudioDialog(
            initialTitle = exportTarget.fileName.substringBeforeLast('.'),
            defaultFormat = uiState.settings.defaultAudioFormat,
            showScopeSelector = false,
            availableScopes = listOf(AudioExportScope.FULL_BOOK),
            onConfirm = { title, format, _ ->
                ensureNotificationPermission()
                viewModel.confirmConvertBookToAudio(title, format)
            },
            onDismiss = viewModel::dismissConvertBookDialog,
        )
    }

    if (uiState.showTimerOverlay) {
        FullScreenCircularTimerOverlay(
            timerActive = uiState.globalPlaybackState.timerActive,
            remainingSeconds = uiState.globalPlaybackState.timerRemainingSeconds,
            onStartTimer = viewModel::startSleepTimer,
            onCancelTimer = viewModel::cancelSleepTimer,
            onDismiss = viewModel::dismissTimerOverlay,
        )
    }

    if (uiState.showCreateRelatoDialog) {
        CreateRelatoDialog(
            initialTitle = uiState.createRelatoInitialTitle,
            initialContent = uiState.createRelatoInitialBody,
            existingFileName = uiState.editingRelato?.fileName,
            folders = uiState.relatoFolders,
            initialFolderPath = uiState.editingRelato?.folderPath
                ?: uiState.selectedRelatoFolderPath?.takeIf { it.isNotBlank() }.orEmpty(),
            onCreateFolder = viewModel::createRelatoFolder,
            onDismiss = viewModel::dismissCreateRelatoDialog,
            onSaveMarkdown = viewModel::saveRelatoFromDialog,
            onOpenWebClipper = { viewModel.openWebClipperDialog() },
        )
    }

    if (uiState.webClipState.isVisible) {
        WebClipperDialog(
            state = uiState.webClipState,
            folders = uiState.relatoFolders,
            onSelectFolder = viewModel::setWebClipFolder,
            onCreateFolder = viewModel::createRelatoFolder,
            onUrlChange = viewModel::updateWebClipUrl,
            onFetchUrl = viewModel::fetchWebUrl,
            onToggleOption = viewModel::updateWebClipOption,
            onSwitchPreview = viewModel::toggleWebClipPreview,
            onMarkdownEdit = viewModel::updateEditedMarkdown,
            onSaveToRelatos = viewModel::saveClippedArticleToRelatos,
            onShareMarkdown = viewModel::shareClippedMarkdown,
            onCopyMarkdown = viewModel::copyClippedMarkdown,
            onDismiss = viewModel::dismissWebClipperDialog,
        )
    }

    val movingRelato = uiState.movingRelatoTarget
    if (movingRelato != null) {
        MoveRelatoFolderDialog(
            relato = movingRelato,
            folders = uiState.relatoFolders,
            onMoveToFolder = { folderPath ->
                viewModel.confirmMoveRelatoToFolder(movingRelato, folderPath)
            },
            onCreateFolderAndMove = { folderName ->
                viewModel.confirmMoveRelatoToFolder(movingRelato, folderName)
            },
            onDismiss = viewModel::dismissMoveRelatoDialog,
        )
    }

    if (uiState.showVaultDialog) {
        VaultPasswordDialog(
            hasPassword = uiState.settings.hasVaultPassword,
            vaultUnlocked = uiState.vaultUnlocked,
            onUnlock = viewModel::unlockVault,
            onSetPassword = viewModel::setVaultPassword,
            onClearPassword = viewModel::clearVaultPassword,
            onLock = viewModel::lockVault,
            onDismiss = viewModel::dismissVaultDialog,
        )
    }
}

@Composable
private fun BooksEditorialHeader(
    viewFilter: LibraryViewFilter,
    isDark: Boolean,
    postersVisible: Boolean,
    timerActive: Boolean,
    timerRemainingSeconds: Int,
    hasVaultPassword: Boolean,
    vaultUnlocked: Boolean,
    menuExpanded: Boolean,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectLightTheme: () -> Unit,
    onSelectDarkTheme: () -> Unit,
    onOpenWebDav: () -> Unit,
    onOpenTtsEngine: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onOpenReadingDiary: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenVault: () -> Unit,
    onLockVault: () -> Unit,
    onSwitchFilter: (LibraryViewFilter) -> Unit,
    onImportClick: () -> Unit,
    onRefreshCovers: () -> Unit,
    onTogglePosters: () -> Unit,
    onEnterSelection: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, start = 20.dp, end = 8.dp, bottom = 6.dp),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (viewFilter) {
                LibraryViewFilter.SAVED -> {
                    Text(
                        text = "Guardados",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LibraryViewFilter.AUDIOBOOKS -> {
                    Text(
                        text = "Audiolibros",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LibraryViewFilter.RELATOS -> {
                    Text(
                        text = "Relatos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LibraryViewFilter.MAIN -> Unit
            }
            Text(
                text = stringResource(R.string.books_header_title),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Acceso rápido a Diario/Gráficas + icono 3 puntos verticales arriba derecha
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onOpenReadingDiary,
                modifier = Modifier.testTag("library_diary_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = "Diario de lectura",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            Box {
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.testTag("library_more_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = onDismissMenu,
                    modifier = Modifier.testTag("library_overflow_menu"),
                ) {
                    DropdownMenuItem(
                        text = { Text("Tema claro") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.LightMode,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = if (!isDark) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else null,
                        onClick = onSelectLightTheme,
                        modifier = Modifier.testTag("menu_theme_light"),
                    )
                    DropdownMenuItem(
                        text = { Text("Tema oscuro") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DarkMode,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = if (isDark) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else null,
                        onClick = onSelectDarkTheme,
                        modifier = Modifier.testTag("menu_theme_dark"),
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Diario de lectura y gráficas") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenReadingDiary,
                        modifier = Modifier.testTag("menu_reading_diary"),
                    )
                    DropdownMenuItem(
                        text = { Text("Audiolibros") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = null,
                            )
                        },
                        onClick = { onSwitchFilter(LibraryViewFilter.AUDIOBOOKS) },
                        modifier = Modifier.testTag("menu_audiobooks"),
                    )
                    DropdownMenuItem(
                        text = { Text("Relatos (Markdown)") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Article,
                                contentDescription = null,
                            )
                        },
                        onClick = { onSwitchFilter(LibraryViewFilter.RELATOS) },
                        modifier = Modifier.testTag("menu_relatos"),
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Sincronizar con WebDAV") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.CloudSync,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenWebDav,
                        modifier = Modifier.testTag("menu_webdav_sync"),
                    )
                    DropdownMenuItem(
                        text = { Text("Motores de Voz") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenTtsEngine,
                        modifier = Modifier.testTag("menu_tts_engine"),
                    )
                    DropdownMenuItem(
                        text = { Text("Configuración de Audios") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenAudioSettings,
                        modifier = Modifier.testTag("menu_audio_settings"),
                    )
                    DropdownMenuItem(
                        text = {
                            val timerSuffix = if (timerActive && timerRemainingSeconds > 0) {
                                " (${TtsTextProcessor.formatDurationClock(timerRemainingSeconds)})"
                            } else {
                                ""
                            }
                            Text("Temporizador$timerSuffix")
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenTimer,
                        modifier = Modifier.testTag("menu_circular_timer"),
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (viewFilter == LibraryViewFilter.MAIN) "Ver Guardados"
                                else "Inicio / Todos",
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            onSwitchFilter(
                                if (viewFilter == LibraryViewFilter.MAIN) LibraryViewFilter.SAVED
                                else LibraryViewFilter.MAIN,
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Importar archivo") },
                        leadingIcon = {
                            Icon(Icons.Default.Add, contentDescription = null)
                        },
                        onClick = onImportClick,
                    )
                    DropdownMenuItem(
                        text = { Text("Actualizar portadas") },
                        leadingIcon = {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                        },
                        onClick = onRefreshCovers,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(if (postersVisible) "Ocultar portadas" else "Mostrar portadas")
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Image, contentDescription = null)
                        },
                        onClick = onTogglePosters,
                    )
                    DropdownMenuItem(
                        text = { Text("Seleccionar libros") },
                        leadingIcon = {
                            Icon(Icons.Default.CheckBox, contentDescription = null)
                        },
                        onClick = onEnterSelection,
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text(
                                when {
                                    !hasVaultPassword -> "Contenido oculto (configurar)"
                                    vaultUnlocked -> "Contenido oculto (desbloqueado)"
                                    else -> "Desbloquear contenido oculto"
                                },
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (vaultUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenVault,
                        modifier = Modifier.testTag("menu_vault_access"),
                    )
                    if (vaultUnlocked) {
                        DropdownMenuItem(
                            text = { Text("Bloquear ocultos ahora") },
                            leadingIcon = {
                                Icon(Icons.Default.VisibilityOff, contentDescription = null)
                            },
                            onClick = onLockVault,
                            modifier = Modifier.testTag("menu_vault_lock"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionHeaderBar(
    selectedCount: Int,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onMoveToSaved: () -> Unit,
    showMoveToSaved: Boolean,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("selection_cancel_button"),
            ) {
                Icon(Icons.Default.Close, contentDescription = "Cancelar selección")
            }
            Text(
                text = "$selectedCount seleccionados",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (showMoveToSaved) {
                IconButton(
                    onClick = onMoveToSaved,
                    modifier = Modifier.testTag("selection_move_saved_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.DriveFileMove,
                        contentDescription = "Mover a Guardados",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("selection_delete_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Borrar seleccionados",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun IosSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = stringResource(R.string.cd_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_search_input"),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Limpiar búsqueda",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterRow(
    currentFilter: LibraryViewFilter,
    onSelectFilter: (LibraryViewFilter) -> Unit,
    onSyncClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterPill(
                label = "Biblioteca",
                selected = currentFilter == LibraryViewFilter.MAIN,
                onClick = { onSelectFilter(LibraryViewFilter.MAIN) },
            )
            FilterPill(
                label = "Audiolibros",
                selected = currentFilter == LibraryViewFilter.AUDIOBOOKS,
                onClick = { onSelectFilter(LibraryViewFilter.AUDIOBOOKS) },
            )
            FilterPill(
                label = "Relatos",
                selected = currentFilter == LibraryViewFilter.RELATOS,
                onClick = { onSelectFilter(LibraryViewFilter.RELATOS) },
            )
            FilterPill(
                label = "Guardados",
                selected = currentFilter == LibraryViewFilter.SAVED,
                onClick = { onSelectFilter(LibraryViewFilter.SAVED) },
            )
        }
        IconButton(
            onClick = onSyncClick,
            modifier = Modifier.testTag("quick_sync_button"),
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Sincronizar ahora",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun BookSectionBlock(
    section: BookSection,
    postersVisible: Boolean,
    selectionMode: Boolean,
    selectedFileNames: Set<String>,
    onBookVisible: (BookItem) -> Unit,
    onBookClick: (BookItem) -> Unit,
    onBookLongPress: (BookItem) -> Unit,
    onToggleFavorite: (BookItem) -> Unit,
    onDownloadBook: (BookItem) -> Unit,
    onConvertToAudio: (BookItem) -> Unit,
    onMoveToSaved: (BookItem) -> Unit,
    onToggleHidden: (BookItem) -> Unit,
    onDeleteBook: (BookItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "${section.books.size} libros",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (postersVisible) {
            // Portadas limpias sin estantes, siguiendo el diseño de la captura 1
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(
                    items = section.books,
                    key = { "${section.id}_${it.fileName}" },
                    contentType = { "book_cover" },
                ) { book ->
                    LaunchedEffect(book.fileName) {
                        onBookVisible(book)
                    }
                    BookCoverTile(
                        book = book,
                        selectionMode = selectionMode,
                        isSelected = book.fileName in selectedFileNames,
                        onClick = { onBookClick(book) },
                        onLongPress = { onBookLongPress(book) },
                        onToggleFavorite = { onToggleFavorite(book) },
                        onDownload = { onDownloadBook(book) },
                        onConvertToAudio = { onConvertToAudio(book) },
                        onMoveToSaved = { onMoveToSaved(book) },
                        onToggleHidden = { onToggleHidden(book) },
                        onDelete = { onDeleteBook(book) },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                section.books.forEach { book ->
                    CompactBookRow(
                        book = book,
                        selectionMode = selectionMode,
                        isSelected = book.fileName in selectedFileNames,
                        onClick = { onBookClick(book) },
                        onLongPress = { onBookLongPress(book) },
                        onToggleFavorite = { onToggleFavorite(book) },
                        onDownload = { onDownloadBook(book) },
                        onConvertToAudio = { onConvertToAudio(book) },
                        onMoveToSaved = { onMoveToSaved(book) },
                        onToggleHidden = { onToggleHidden(book) },
                        onDelete = { onDeleteBook(book) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCoverTile(
    book: BookItem,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onConvertToAudio: () -> Unit,
    onMoveToSaved: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
) {
    var contextMenuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val pct = (book.progress * 100).toInt()

    Column(
        modifier = Modifier
            .width(114.dp)
            .testTag("book_tile_${book.fileName}"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .shadow(
                    elevation = 6.dp,
                    shape = RoundedCornerShape(8.dp),
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                )
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = if (isSelected) 2.5.dp else 0.5.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(8.dp),
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongPress,
                ),
        ) {
            val coverFile = book.localCoverPath?.let(::File)?.takeIf { it.exists() }
            if (coverFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(coverFile)
                        .crossfade(false)
                        .build(),
                    contentDescription = book.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                CoverFallbackArtwork(book = book)
            }

            // Badge de progreso discreto si ya se empezó a leer
            if (pct > 0) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }

            // Indicador de selección o botón rápido de menú/favorito
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Black.copy(alpha = 0.45f),
                        )
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Seleccionado",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            } else if (book.isFavorite) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Favorito",
                    tint = Color(0xFFFFC107),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp),
                )
            }

            Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                IconButton(
                    onClick = { contextMenuExpanded = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Acciones del libro",
                        tint = Color.White,
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                            .padding(2.dp),
                    )
                }
                if (book.isHidden) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Libro oculto",
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(18.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            .padding(3.dp),
                    )
                }

                BookContextDropdown(
                    expanded = contextMenuExpanded,
                    book = book,
                    onDismiss = { contextMenuExpanded = false },
                    onToggleFavorite = {
                        contextMenuExpanded = false
                        onToggleFavorite()
                    },
                    onDownload = {
                        contextMenuExpanded = false
                        onDownload()
                    },
                    onConvertToAudio = {
                        contextMenuExpanded = false
                        onConvertToAudio()
                    },
                    onMoveToSaved = {
                        contextMenuExpanded = false
                        onMoveToSaved()
                    },
                    onToggleHidden = {
                        contextMenuExpanded = false
                        onToggleHidden()
                    },
                    onDelete = {
                        contextMenuExpanded = false
                        onDelete()
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = book.fileName.substringBeforeLast('.'),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = book.format.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CoverFallbackArtwork(book: BookItem) {
    val bgTint = when (book.format.name) {
        "EPUB" -> Color(0xFF283593)
        "PDF" -> Color(0xFF9E2A2B)
        "CBZ" -> Color(0xFF1D6F57)
        else -> Color(0xFF4A3F7A)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgTint)
            .padding(10.dp),
    ) {
        Text(
            text = book.format.label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.TopStart),
        )
        Text(
            text = book.fileName.substringBeforeLast('.'),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactBookRow(
    book: BookItem,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onConvertToAudio: () -> Unit,
    onMoveToSaved: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val pct = (book.progress * 100).toInt()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (book.isHidden) "${book.fileName} (Oculto)" else book.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${book.format.label} · $pct% leído",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!selectionMode) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (book.isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                        contentDescription = "Favorito",
                        tint = if (book.isFavorite) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Opciones")
                    }
                    BookContextDropdown(
                        expanded = menuExpanded,
                        book = book,
                        onDismiss = { menuExpanded = false },
                        onToggleFavorite = {
                            menuExpanded = false
                            onToggleFavorite()
                        },
                        onDownload = {
                            menuExpanded = false
                            onDownload()
                        },
                        onConvertToAudio = {
                            menuExpanded = false
                            onConvertToAudio()
                        },
                        onMoveToSaved = {
                            menuExpanded = false
                            onMoveToSaved()
                        },
                        onToggleHidden = {
                            menuExpanded = false
                            onToggleHidden()
                        },
                        onDelete = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookContextDropdown(
    expanded: Boolean,
    book: BookItem,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onConvertToAudio: () -> Unit,
    onMoveToSaved: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(if (book.isFavorite) "Quitar favorito" else "Favorito") },
            leadingIcon = {
                Icon(
                    imageVector = if (book.isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                    contentDescription = null,
                )
            },
            onClick = onToggleFavorite,
        )
        if (book.format == BookFormat.EPUB || book.format == BookFormat.PDF) {
            DropdownMenuItem(
                text = { Text("Convertir a audio") },
                leadingIcon = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                onClick = onConvertToAudio,
            )
        }
        DropdownMenuItem(
            text = { Text("Descargar al dispositivo") },
            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
            onClick = onDownload,
        )
        if (!book.isSaved) {
            DropdownMenuItem(
                text = { Text("Mover a Guardados") },
                leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null) },
                onClick = onMoveToSaved,
            )
        }
        DropdownMenuItem(
            text = { Text(if (book.isHidden) "Mostrar en biblioteca" else "Ocultar libro") },
            leadingIcon = {
                Icon(
                    imageVector = if (book.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = null,
                )
            },
            onClick = onToggleHidden,
        )
        DropdownMenuItem(
            text = { Text("Eliminar") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            onClick = onDelete,
        )
    }
}

@Composable
private fun EmptyLibraryState(
    errorMessage: String?,
    onConfigureWebDav: () -> Unit,
    onImportBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.AutoStories,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Tu biblioteca está vacía",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = errorMessage
                ?: "Conecta tu servidor WebDAV desde el menú ⋮ o importa archivos EPUB, PDF, CBZ o CBR.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onConfigureWebDav,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp),
            ) {
                Text("Configurar WebDAV")
            }
            Button(
                onClick = onImportBook,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp),
            ) {
                Text("Importar")
            }
        }
    }
}

@Composable
fun TtsEnginePickerDialog(
    engines: List<TtsEngineOption>,
    selectedPackage: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Motor de voz (TTS)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(null) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selectedPackage.isNullOrBlank(),
                        onClick = { onSelect(null) },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Predeterminado del sistema",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (engines.isEmpty()) {
                    Text(
                        text = "No se detectaron motores TTS adicionales en el dispositivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    engines.forEach { engine ->
                        val isSelected = selectedPackage == engine.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(engine.packageName) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelect(engine.packageName) },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = engine.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = engine.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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

@Composable
private fun AudiobooksSectionContent(
    audiobooks: List<AudiobookGroup>,
    audiobookPlaybackState: AudiobookPlaybackState,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenAudiobook: (AudiobookGroup) -> Unit,
    onTogglePlayAudiobook: (AudiobookGroup) -> Unit,
    onImportAudiobooks: () -> Unit,
    onToggleHidden: (AudiobookGroup) -> Unit,
    onDeleteAudiobook: (AudiobookGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (audiobooks.isEmpty()) {
        Column(
            modifier = modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                modifier = Modifier.size(64.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Sin audiolibros todavía",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Convierte cualquier EPUB, PDF o Relato a audio (su portada se guardará como cover.jpg) o importa archivos MP3, M4A o WAV.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onImportAudiobooks,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar archivos de audio")
            }
        }
    } else {
        val greeting = remember {
            when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 6..12 -> "Buenos días"
                in 13..20 -> "Buenas tardes"
                else -> "Buenas noches"
            }
        }
        val activeKey = audiobookPlaybackState.audiobookKey
        val heroGroup = remember(audiobooks, activeKey) {
            audiobooks.firstOrNull { it.key == activeKey }
                ?: audiobooks.maxByOrNull { it.updatedAt }
                ?: audiobooks.first()
        }
        val otherAudiobooks = remember(audiobooks, heroGroup.key) {
            audiobooks.filterNot { it.key == heroGroup.key }
        }
        val inProgressCount = remember(audiobooks, activeKey) {
            val started = audiobooks.count { it.progressFraction > 0.005f || it.key == activeKey }
            if (started > 0) started else audiobooks.size
        }

        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 30.sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (inProgressCount == 1) {
                                "1 audiolibro en progreso"
                            } else {
                                "$inProgressCount audiolibros en progreso"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = onImportAudiobooks,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Añadir")
                    }
                }
            }

            item(key = "audiobook_hero_${heroGroup.key}") {
                val isHeroActive = heroGroup.key == activeKey && audiobookPlaybackState.isActive
                HeroContinueListeningCard(
                    group = heroGroup,
                    isHeroActive = isHeroActive,
                    isPlaying = isHeroActive && audiobookPlaybackState.isPlaying,
                    livePlaybackState = if (isHeroActive) audiobookPlaybackState else null,
                    onCardClick = { onOpenAudiobook(heroGroup) },
                    onTogglePlayPause = { onTogglePlayAudiobook(heroGroup) },
                    onToggleHidden = { onToggleHidden(heroGroup) },
                    onDelete = { onDeleteAudiobook(heroGroup) },
                )
            }

            if (otherAudiobooks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Actuales",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Text(
                                text = "${otherAudiobooks.size}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                items(
                    items = otherAudiobooks,
                    key = { it.key },
                    contentType = { "audiobook_card" },
                ) { group ->
                    val isCurrent = group.key == activeKey && audiobookPlaybackState.isActive
                    AudiobookGroupCard(
                        group = group,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && audiobookPlaybackState.isPlaying,
                        livePlaybackState = if (isCurrent) audiobookPlaybackState else null,
                        onClick = { onOpenAudiobook(group) },
                        onTogglePlayPause = { onTogglePlayAudiobook(group) },
                        onToggleHidden = { onToggleHidden(group) },
                        onDelete = { onDeleteAudiobook(group) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroContinueListeningCard(
    group: AudiobookGroup,
    isHeroActive: Boolean,
    isPlaying: Boolean,
    livePlaybackState: AudiobookPlaybackState?,
    onCardClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val pct = if (livePlaybackState != null) {
        livePlaybackState.bookProgressPercent
    } else {
        (group.progressFraction * 100f).toInt().coerceIn(0, 100)
    }
    val remainingMs = if (livePlaybackState != null) {
        livePlaybackState.totalRemainingMs
    } else {
        (group.totalDurationMs - group.totalCompletedMs).coerceAtLeast(0L)
    }
    val remainingLabel = when {
        remainingMs > 0L -> "${AudiobookPlaybackManager.formatClock(remainingMs)} restantes"
        group.episodes.size > 1 -> "${group.episodes.size} episodios"
        else -> "Listo para escuchar"
    }
    val subtitleText = when {
        livePlaybackState?.currentEpisode != null -> {
            val epNum = livePlaybackState.currentEpisodeIndex + 1
            val totalEps = livePlaybackState.episodes.size.coerceAtLeast(1)
            if (totalEps > 1) "Episodio $epNum de $totalEps · ${livePlaybackState.currentEpisode?.title}"
            else livePlaybackState.currentEpisode?.title ?: "Audiolibro"
        }
        group.episodes.size > 1 -> {
            val epIdx = group.currentEpisodeIndex.coerceIn(0, group.episodes.lastIndex)
            "Episodio ${epIdx + 1} de ${group.episodes.size}"
        }
        else -> {
            val fmt = group.episodes.firstOrNull()?.format?.extension?.uppercase() ?: "AUDIO"
            if (group.isHidden) "Oculto · $fmt" else fmt
        }
    }

    val heroBrush = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
        ),
    )

    Surface(
        onClick = onCardClick,
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        ),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audiobook_hero_card_${group.key}"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroBrush)
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .shadow(6.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        val coverFile = group.coverPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                        if (coverFile != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(coverFile)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = group.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.primaryContainer,
                                            ),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Headphones,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(38.dp),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Seguir escuchando",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Opciones del audiolibro",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Abrir reproductor") },
                                        leadingIcon = { Icon(Icons.Default.Headphones, null) },
                                        onClick = {
                                            menuExpanded = false
                                            onCardClick()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (group.isHidden) "Mostrar audiolibro" else "Ocultar audiolibro") },
                                        leadingIcon = {
                                            Icon(
                                                if (group.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                null,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onToggleHidden()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                null,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onDelete()
                                        },
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (group.isHidden) "${group.title} (Oculto)" else group.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$pct% del libro",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = remainingLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    ScallopedPlayButton(
                        isPlaying = isPlaying,
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("audiobook_hero_play_button"),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScallopedPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fillColor = MaterialTheme.colorScheme.primary
    val iconColor = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier
            .size(58.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = size.minDimension / 2f
            val lobes = 10
            val steps = 120
            val path = Path()
            for (i in 0..steps) {
                val angle = (2.0 * PI * i / steps)
                val r = maxR * (0.91 + 0.085 * cos(lobes * angle)).toFloat()
                val x = cx + r * cos(angle).toFloat()
                val y = cy + r * sin(angle).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path = path, color = fillColor)
        }
        Icon(
            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "Pausar audiolibro" else "Reproducir audiolibro",
            tint = iconColor,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun AudiobookGroupCard(
    group: AudiobookGroup,
    isCurrent: Boolean,
    isPlaying: Boolean,
    livePlaybackState: AudiobookPlaybackState?,
    onClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val progressFraction = if (livePlaybackState != null) {
        (livePlaybackState.bookProgressPercent / 100f).coerceIn(0f, 1f)
    } else {
        group.progressFraction.coerceIn(0f, 1f)
    }
    val remainingMs = if (livePlaybackState != null) {
        livePlaybackState.totalRemainingMs
    } else {
        (group.totalDurationMs - group.totalCompletedMs).coerceAtLeast(0L)
    }
    val remainingClock = if (remainingMs > 0L) {
        "${AudiobookPlaybackManager.formatClock(remainingMs)} restantes"
    } else if (group.episodes.size > 1) {
        "${group.episodes.size} ep."
    } else {
        group.episodes.firstOrNull()?.format?.extension?.uppercase() ?: "AUDIO"
    }
    val subtitleLabel = if (group.episodes.size > 1) {
        "Episodio ${group.currentEpisodeIndex.coerceIn(0, group.episodes.lastIndex) + 1} de ${group.episodes.size}"
    } else {
        group.episodes.firstOrNull()?.title?.takeIf { !it.equals(group.title, ignoreCase = true) }
            ?: "1 episodio · ${group.episodes.firstOrNull()?.format?.extension?.uppercase() ?: "AUDIO"}"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = BorderStroke(
            width = if (isCurrent) 1.4.dp else 1.dp,
            color = if (isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audiobook_card_${group.key}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                val coverFile = group.coverPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                if (coverFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(coverFile)
                            .crossfade(false)
                            .build(),
                        contentDescription = group.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (group.isHidden) "${group.title} (Oculto)" else group.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                    Text(
                        text = remainingClock,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Acciones del audiolibro",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isPlaying) "Pausar" else "Reproducir") },
                        leadingIcon = {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                        },
                        onClick = {
                            menuExpanded = false
                            onTogglePlayPause()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Abrir reproductor") },
                        leadingIcon = { Icon(Icons.Default.Headphones, null) },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (group.isHidden) "Mostrar audiolibro" else "Ocultar audiolibro") },
                        leadingIcon = {
                            Icon(
                                if (group.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleHidden()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TtsMiniPlayerBar(
    ttsSession: TtsActiveSessionState,
    globalPlaybackState: GlobalTtsPlaybackState,
    onOpenReader: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    val isCurrentlyPlaying = ttsSession.isPlaying && !ttsSession.isPaused
    val subtitle = buildString {
        append(if (isCurrentlyPlaying) "Escuchando" else "En pausa")
        val loc = ttsSession.currentLocationLabel.ifBlank { globalPlaybackState.chapterLabel }
        if (loc.isNotBlank()) {
            append(" · ")
            append(loc)
        }
    }
    Surface(
        onClick = onOpenReader,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("tts_mini_player"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = "Lectura por voz",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ttsSession.bookTitle.ifBlank { ttsSession.fileName.substringBeforeLast('.') },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tts_mini_play_pause"),
            ) {
                Icon(
                    imageVector = if (isCurrentlyPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isCurrentlyPlaying) "Pausar lectura" else "Reanudar lectura",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tts_mini_close"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Detener lectura por voz",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AudiobookMiniPlayerBar(
    playbackState: AudiobookPlaybackState,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        onClick = onOpenPlayer,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("audiobook_mini_player"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val coverFile = playbackState.coverPath?.let(::File)?.takeIf { it.exists() }
                if (coverFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(coverFile)
                            .crossfade(false)
                            .build(),
                        contentDescription = playbackState.audiobookTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playbackState.currentEpisode?.title ?: playbackState.audiobookTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playbackState.audiobookTitle} · ${playbackState.bookProgressPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("audiobook_mini_play_pause"),
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (playbackState.isPlaying) "Pausar" else "Reproducir",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("audiobook_mini_close"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar reproductor",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun MoveRelatoFolderDialog(
    relato: RelatoItem,
    folders: List<RelatoFolder>,
    onMoveToFolder: (String) -> Unit,
    onCreateFolderAndMove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedPath by remember(relato.fileName) { mutableStateOf(relato.folderPath) }
    var newFolderName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover relato a carpeta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = relato.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedPath = "" }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selectedPath.isBlank() && newFolderName.isBlank(),
                        onClick = {
                            newFolderName = ""
                            selectedPath = ""
                        },
                    )
                    Text("Principal (raíz de Relatos)")
                }
                folders.forEach { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                newFolderName = ""
                                selectedPath = folder.path
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedPath.equals(folder.path, ignoreCase = true) && newFolderName.isBlank(),
                            onClick = {
                                newFolderName = ""
                                selectedPath = folder.path
                            },
                        )
                        Text("${folder.name} (${folder.count})")
                    }
                }
                HorizontalDivider()
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it.take(40) },
                    label = { Text("O crear nueva carpeta") },
                    placeholder = { Text("Ej. Misterio") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("move_relato_new_folder_input"),
                )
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
                    val newTrim = newFolderName.trim()
                    if (newTrim.isNotEmpty()) {
                        onCreateFolderAndMove(newTrim)
                    } else {
                        onMoveToFolder(selectedPath)
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("confirm_move_relato_button"),
            ) {
                Text("Mover")
            }
        },
    )
}

@Composable
private fun VaultPasswordDialog(
    hasPassword: Boolean,
    vaultUnlocked: Boolean,
    onUnlock: (String) -> Unit,
    onSetPassword: (String) -> Unit,
    onClearPassword: () -> Unit,
    onLock: () -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    !hasPassword -> "Configurar clave de ocultos"
                    vaultUnlocked -> "Contenido oculto desbloqueado"
                    else -> "Desbloquear contenido oculto"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when {
                        !hasPassword -> "Crea una contraseña para poder ocultar libros, relatos o audiolibros de la vista principal."
                        vaultUnlocked -> "Los elementos ocultos son visibles ahora. Puedes bloquearlos o cambiar la contraseña."
                        else -> "Introduce tu contraseña para ver temporalmente los libros, relatos y audiolibros ocultos."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!hasPassword || vaultUnlocked) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(if (!hasPassword) "Nueva contraseña" else "Cambiar contraseña (opcional)") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassword) "Ocultar clave" else "Mostrar clave",
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_password_input"),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirmar contraseña") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_password_confirm_input"),
                    )
                    if (vaultUnlocked) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onLock,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vault_lock_now_button"),
                            ) {
                                Text("Bloquear")
                            }
                            TextButton(
                                onClick = onClearPassword,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Quitar clave", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassword) "Ocultar clave" else "Mostrar clave",
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_unlock_password_input"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        },
        confirmButton = {
            if (!hasPassword || vaultUnlocked) {
                val canSave = password.trim().length >= 3 && password == confirmPassword
                Button(
                    onClick = { onSetPassword(password) },
                    enabled = canSave,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("vault_save_password_button"),
                ) {
                    Text(if (!hasPassword) "Guardar clave" else "Actualizar clave")
                }
            } else {
                Button(
                    onClick = { onUnlock(password) },
                    enabled = password.isNotBlank(),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("vault_unlock_button"),
                ) {
                    Text("Desbloquear")
                }
            }
        },
    )
}




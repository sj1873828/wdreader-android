package com.example.ui.library

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.audio.AudioExportCoordinator
import com.example.data.audio.AudiobookPlaybackManager
import com.example.data.local.SettingsRepository
import com.example.data.model.AudioExportFormat
import com.example.data.model.AudioExportState
import com.example.data.model.AudiobookGroup
import com.example.data.model.AudiobookPlaybackState
import com.example.data.model.BookFormat
import com.example.data.model.BookItem
import com.example.data.model.ExportedAudioItem
import com.example.data.model.GlobalTtsPlaybackState
import com.example.data.model.RelatoFolder
import com.example.data.model.RelatoItem
import com.example.data.model.RelatoSearchHistoryItem
import com.example.data.model.RelatoSearchHit
import com.example.data.model.SharedImportOutcome
import com.example.data.model.SharedIncomingPayload
import com.example.data.model.TtsActiveSessionState
import com.example.data.model.WebClipOptions
import com.example.data.model.WebClipUiState
import com.example.data.model.WebDavConfig
import com.example.data.repository.LibraryRepository
import com.example.data.tts.TtsPlaybackCoordinator
import com.example.data.tts.TtsReaderSessionManager
import com.example.data.tts.TtsRemoteCommand
import com.example.data.util.TextSearchUtils
import com.example.di.AppContainer
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val ttsPlaybackCoordinator: TtsPlaybackCoordinator,
    private val ttsReaderSessionManager: TtsReaderSessionManager,
    private val audioExportCoordinator: AudioExportCoordinator,
    private val audiobookPlaybackManager: AudiobookPlaybackManager,
) : ViewModel() {

    private val viewFilterFlow = MutableStateFlow(
        LibraryViewFilter.entries.firstOrNull {
            it.name == savedStateHandle.get<String>(KEY_VIEW_FILTER)
        } ?: LibraryViewFilter.MAIN,
    )
    private val searchQueryFlow = MutableStateFlow(savedStateHandle.get<String>(KEY_SEARCH) ?: "")
    private val selectionModeFlow = MutableStateFlow(false)
    private val selectedFilesFlow = MutableStateFlow<Set<String>>(emptySet())
    private val syncingFlow = MutableStateFlow(false)
    private val webDavDialogFlow = MutableStateFlow(false)
    private val testingWebDavFlow = MutableStateFlow(false)
    private val webDavStatusFlow = MutableStateFlow<String?>(null)
    private val audioSettingsDialogFlow = MutableStateFlow(false)
    private val timerOverlayFlow = MutableStateFlow(false)
    private val exportTargetBookFlow = MutableStateFlow<BookItem?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    private val showCreateRelatoFlow = MutableStateFlow(false)
    private val editingRelatoFlow = MutableStateFlow<RelatoItem?>(null)
    private val createRelatoPrefillFlow = MutableStateFlow("" to "")
    private val webClipStateFlow = MutableStateFlow(WebClipUiState())
    private val selectedRelatoFolderFlow = MutableStateFlow<String?>(null)
    private val relatoSearchResultsFlow = MutableStateFlow<List<RelatoSearchHit>?>(null)
    private val activeRelatoSearchQueryFlow = MutableStateFlow("")
    private val isSearchingRelatosFlow = MutableStateFlow(false)
    private val movingRelatoTargetFlow = MutableStateFlow<RelatoItem?>(null)
    private val showVaultDialogFlow = MutableStateFlow(false)

    private val eventsChannel = Channel<LibraryEvent>(Channel.BUFFERED)
    val events: Flow<LibraryEvent> = eventsChannel.receiveAsFlow()

    private var pendingExportBook: BookItem? = null
    private val requestedCoverExtractions = mutableSetOf<String>()
    private var latestAllRelatos: List<RelatoItem> = emptyList()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val booksFlow = viewFilterFlow.flatMapLatest { filter ->
        libraryRepository.observeBooks(isSaved = filter == LibraryViewFilter.SAVED)
    }

    private val relatosCoreFlow = combine(
        libraryRepository.observeRelatos(),
        libraryRepository.observeRelatoFolders(),
        showCreateRelatoFlow,
        editingRelatoFlow,
        createRelatoPrefillFlow,
    ) { relatos, folders, showCreate, editingRelato, prefill ->
        latestAllRelatos = relatos
        RelatosCoreBundle(
            relatos = relatos,
            folders = folders,
            showCreateDialog = showCreate,
            editingRelato = editingRelato,
            initialTitle = prefill.first,
            initialBody = prefill.second,
        )
    }

    private val relatosSearchFlow = combine(
        selectedRelatoFolderFlow,
        libraryRepository.observeRelatoSearchHistory(),
        relatoSearchResultsFlow,
        activeRelatoSearchQueryFlow,
        isSearchingRelatosFlow,
    ) { selectedFolder, history, results, activeQuery, searching ->
        RelatosSearchBundle(
            selectedFolderPath = selectedFolder,
            history = history,
            results = results,
            activeQuery = activeQuery,
            isSearching = searching,
        )
    }

    private val relatosAndVaultFlow = combine(
        relatosCoreFlow,
        relatosSearchFlow,
        webClipStateFlow,
        movingRelatoTargetFlow,
        combine(settingsRepository.vaultUnlockedFlow, showVaultDialogFlow) { unlocked, showDlg ->
            unlocked to showDlg
        },
    ) { core, search, webClip, movingTarget, vaultPair ->
        RelatosVaultBundle(
            core = core,
            search = search,
            webClipState = webClip,
            movingRelatoTarget = movingTarget,
            vaultUnlocked = vaultPair.first,
            showVaultDialog = vaultPair.second,
        )
    }

    private val catalogFlow = combine(booksFlow, relatosAndVaultFlow) { books, relatosBundle ->
        books to relatosBundle
    }

    private val metaStateFlow = combine(
        viewFilterFlow,
        searchQueryFlow,
        selectionModeFlow,
        selectedFilesFlow,
        syncingFlow,
    ) { filter, query, selMode, selected, syncing ->
        MetaFlags(filter, query, selMode, selected, syncing)
    }

    private val dialogStateFlow = combine(
        webDavDialogFlow,
        testingWebDavFlow,
        webDavStatusFlow,
        errorMessageFlow,
        combine(
            audioSettingsDialogFlow,
            timerOverlayFlow,
            exportTargetBookFlow,
        ) { audioDlg, timerDlg, targetBook ->
            Triple(audioDlg, timerDlg, targetBook)
        },
    ) { showDialog, testing, status, err, extraDialogs ->
        DialogFlags(
            showWebDavDialog = showDialog,
            isTestingWebDav = testing,
            webDavTestStatus = status,
            errorMessage = err,
            showAudioSettingsDialog = extraDialogs.first,
            showTimerOverlay = extraDialogs.second,
            exportTargetBook = extraDialogs.third,
        )
    }

    private val audioAndPlaybackFlow = combine(
        libraryRepository.observeExportedAudios(),
        audioExportCoordinator.state,
        combine(
            ttsPlaybackCoordinator.state,
            ttsReaderSessionManager.sessionState,
        ) { globalTts, ttsSession -> globalTts to ttsSession },
        libraryRepository.observeAudiobooks(),
        audiobookPlaybackManager.state,
    ) { audios, exportState, ttsPair, audiobooks, audiobookPlayback ->
        AudioBundle(
            audios = audios,
            exportState = exportState,
            playbackState = ttsPair.first,
            ttsSessionState = ttsPair.second,
            audiobooks = audiobooks,
            audiobookPlayback = audiobookPlayback,
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        catalogFlow,
        settingsRepository.settingsFlow,
        metaStateFlow,
        dialogStateFlow,
        audioAndPlaybackFlow,
    ) { (books, relatosBundle), settings, meta, dialog, audioBundle ->
        val vaultUnlocked = relatosBundle.vaultUnlocked
        val visibleBooks = if (vaultUnlocked) books else books.filterNot { it.isHidden }
        val visibleAudiobooks = if (vaultUnlocked) audioBundle.audiobooks else audioBundle.audiobooks.filterNot { it.isHidden }
        val visibleRelatos = if (vaultUnlocked) relatosBundle.core.relatos else relatosBundle.core.relatos.filterNot { it.isHidden }

        val filtered = if (meta.searchQuery.isBlank()) {
            visibleBooks
        } else {
            visibleBooks.filter { TextSearchUtils.matchesAllTokens(it.fileName, meta.searchQuery) }
        }
        val filteredAudiobooks = if (meta.searchQuery.isBlank()) {
            visibleAudiobooks
        } else {
            visibleAudiobooks.filter { group ->
                TextSearchUtils.matchesAllTokens(group.title, meta.searchQuery) ||
                    group.episodes.any { ep -> TextSearchUtils.matchesAllTokens(ep.title, meta.searchQuery) }
            }
        }

        val selectedFolder = relatosBundle.search.selectedFolderPath
        val folderFilteredRelatos = when {
            selectedFolder == null -> visibleRelatos
            selectedFolder.isEmpty() -> visibleRelatos.filter { it.folderPath.isBlank() }
            else -> visibleRelatos.filter { it.folderPath.equals(selectedFolder, ignoreCase = true) }
        }
        val filteredRelatos = if (meta.searchQuery.isBlank()) {
            folderFilteredRelatos
        } else {
            folderFilteredRelatos.filter { relato ->
                TextSearchUtils.matchesAllTokens(relato.title, meta.searchQuery) ||
                    TextSearchUtils.matchesAllTokens(relato.fileName, meta.searchQuery) ||
                    (!relato.author.isNullOrBlank() && TextSearchUtils.matchesAllTokens(relato.author, meta.searchQuery))
            }
        }

        val visibleFolderCounts = visibleRelatos.groupBy { it.folderPath }
        val effectiveFolders = relatosBundle.core.folders.map { folder ->
            folder.copy(count = visibleFolderCounts[folder.path]?.size ?: 0)
        }
        val visibleSearchResults = relatosBundle.search.results?.let { hits ->
            if (vaultUnlocked) {
                hits
            } else {
                val visibleNames = visibleRelatos.mapTo(mutableSetOf()) { it.fileName }
                hits.filter { it.fileName in visibleNames }
            }
        }

        val effectiveWebClipState = if (relatosBundle.webClipState.article == null && !relatosBundle.webClipState.isUserEdited) {
            relatosBundle.webClipState.copy(options = settings.webClipOptions)
        } else {
            relatosBundle.webClipState
        }
        val sections = buildSections(filtered, meta.viewFilter)
        LibraryUiState(
            isLoading = false,
            isSyncing = meta.isSyncing,
            viewFilter = meta.viewFilter,
            searchQuery = meta.searchQuery,
            selectionMode = meta.selectionMode,
            selectedFileNames = meta.selectedFileNames,
            sections = sections,
            audiobooks = filteredAudiobooks,
            relatos = filteredRelatos,
            relatoFolders = effectiveFolders,
            selectedRelatoFolderPath = selectedFolder,
            relatoSearchHistory = relatosBundle.search.history,
            relatoSearchResults = visibleSearchResults,
            activeRelatoSearchQuery = relatosBundle.search.activeQuery,
            isSearchingRelatos = relatosBundle.search.isSearching,
            movingRelatoTarget = relatosBundle.movingRelatoTarget,
            vaultUnlocked = vaultUnlocked,
            showVaultDialog = relatosBundle.showVaultDialog,
            allBooksCount = filtered.size,
            settings = settings,
            showWebDavDialog = dialog.showWebDavDialog,
            isTestingWebDav = dialog.isTestingWebDav,
            webDavTestStatus = dialog.webDavTestStatus,
            showAudioSettingsDialog = dialog.showAudioSettingsDialog,
            showTimerOverlay = dialog.showTimerOverlay,
            exportTargetBook = dialog.exportTargetBook,
            exportedAudios = audioBundle.audios,
            audioExportState = audioBundle.exportState,
            globalPlaybackState = audioBundle.playbackState,
            ttsSessionState = audioBundle.ttsSessionState,
            audiobookPlaybackState = audioBundle.audiobookPlayback,
            showCreateRelatoDialog = relatosBundle.core.showCreateDialog,
            editingRelato = relatosBundle.core.editingRelato,
            createRelatoInitialTitle = relatosBundle.core.initialTitle,
            createRelatoInitialBody = relatosBundle.core.initialBody,
            webClipState = effectiveWebClipState,
            errorMessage = dialog.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(isLoading = true),
    )

    init {
        syncWithWebDav(silent = true)
    }

    fun onSearchQueryChange(query: String) {
        savedStateHandle[KEY_SEARCH] = query
        searchQueryFlow.value = query
    }

    fun switchView(filter: LibraryViewFilter) {
        savedStateHandle[KEY_VIEW_FILTER] = filter.name
        viewFilterFlow.value = filter
        exitSelectionMode()
        syncWithWebDav(silent = true)
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    fun togglePostersVisible() {
        viewModelScope.launch {
            val current = uiState.value.settings.postersVisible
            settingsRepository.setPostersVisible(!current)
        }
    }

    fun openWebDavDialog() {
        webDavStatusFlow.value = null
        webDavDialogFlow.value = true
    }

    fun dismissWebDavDialog() {
        webDavDialogFlow.value = false
    }

    fun openAudioSettingsDialog() {
        audioSettingsDialogFlow.value = true
    }

    fun dismissAudioSettingsDialog() {
        audioSettingsDialogFlow.value = false
    }

    fun setDefaultAudioFormat(format: AudioExportFormat) {
        viewModelScope.launch {
            settingsRepository.setDefaultAudioFormat(format)
        }
    }

    fun setCustomAudioDirectory(uriString: String?) {
        viewModelScope.launch {
            settingsRepository.setCustomAudioDirUri(uriString)
        }
    }

    fun setAutoSyncAudioWebDav(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoSyncAudioWebDav(enabled)
        }
    }

    fun deleteExportedAudio(item: ExportedAudioItem) {
        viewModelScope.launch {
            libraryRepository.deleteExportedAudio(item)
            eventsChannel.send(LibraryEvent.ShowMessage("Audio eliminado"))
        }
    }

    fun openTimerOverlay() {
        timerOverlayFlow.value = true
    }

    fun dismissTimerOverlay() {
        timerOverlayFlow.value = false
    }

    fun startSleepTimer(minutes: Int) {
        ttsPlaybackCoordinator.startSleepTimer(minutes)
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShowMessage("Temporizador iniciado: $minutes min"))
        }
    }

    fun cancelSleepTimer() {
        ttsPlaybackCoordinator.cancelSleepTimer()
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShowMessage("Temporizador cancelado"))
        }
    }

    fun requestConvertBookToAudio(book: BookItem) {
        if (book.format != BookFormat.EPUB && book.format != BookFormat.PDF) {
            viewModelScope.launch {
                eventsChannel.send(LibraryEvent.ShowMessage("Conversión disponible para EPUB y PDF"))
            }
            return
        }
        exportTargetBookFlow.value = book
    }

    fun dismissConvertBookDialog() {
        exportTargetBookFlow.value = null
    }

    fun confirmConvertBookToAudio(title: String, format: AudioExportFormat) {
        val target = exportTargetBookFlow.value ?: return
        exportTargetBookFlow.value = null
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShowMessage("Preparando texto para audio..."))
            val textResult = libraryRepository.extractBookPlainText(target)
            textResult.fold(
                onSuccess = { plainText ->
                    if (plainText.isBlank()) {
                        eventsChannel.send(LibraryEvent.ShowMessage("No se encontró texto legible en este libro"))
                    } else {
                        audioExportCoordinator.enqueueExport(
                            bookFileName = target.fileName,
                            title = title,
                            rawText = plainText,
                            format = format,
                        )
                        eventsChannel.send(
                            LibraryEvent.ShowMessage(
                                "Convirtiendo a ${format.extension.uppercase()} en segundo plano",
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error leyendo libro: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun cancelAudioExport() {
        audioExportCoordinator.cancelActiveExport()
    }

    fun dispatchPlaybackCommand(command: TtsRemoteCommand) {
        ttsPlaybackCoordinator.dispatchCommand(command)
    }

    fun testWebDavConnection(config: WebDavConfig) {
        viewModelScope.launch {
            testingWebDavFlow.value = true
            webDavStatusFlow.value = null
            val result = libraryRepository.testWebDavConnection(config)
            testingWebDavFlow.value = false
            webDavStatusFlow.value = result.fold(
                onSuccess = { "Conexión correcta con WebDAV" },
                onFailure = { "Error de conexión: ${it.localizedMessage ?: "No accesible"}" },
            )
        }
    }

    fun saveAndSyncWebDav(config: WebDavConfig) {
        viewModelScope.launch {
            settingsRepository.updateWebDavConfig(config)
            webDavDialogFlow.value = false
            syncWithWebDav(silent = false)
        }
    }

    fun openAudiobook(group: AudiobookGroup, autoPlay: Boolean = false) {
        audiobookPlaybackManager.openAudiobook(group, autoPlay = autoPlay)
    }

    fun togglePlayAudiobook(group: AudiobookGroup) {
        val cur = audiobookPlaybackManager.state.value
        if (cur.isActive && cur.audiobookKey == group.key) {
            audiobookPlaybackManager.togglePlayPause()
        } else {
            audiobookPlaybackManager.openAudiobook(group, autoPlay = true)
        }
    }

    fun toggleMiniPlayerPlayPause() {
        audiobookPlaybackManager.togglePlayPause()
    }

    fun stopMiniPlayer() {
        audiobookPlaybackManager.stop()
    }

    fun toggleTtsMiniPlayerPlayPause() {
        ttsPlaybackCoordinator.dispatchCommand(TtsRemoteCommand.TogglePlayPause)
    }

    fun stopTtsMiniPlayer() {
        ttsReaderSessionManager.stop()
    }

    fun importAudiobooks(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            syncingFlow.value = true
            eventsChannel.send(LibraryEvent.ShowMessage("Importando audiolibro..."))
            val res = libraryRepository.importAudiobookFiles(uris)
            syncingFlow.value = false
            res.fold(
                onSuccess = { group ->
                    eventsChannel.send(LibraryEvent.ShowMessage("Audiolibro añadido: ${group.title}"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al importar audio: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun deleteAudiobook(group: AudiobookGroup) {
        viewModelScope.launch {
            if (audiobookPlaybackManager.state.value.audiobookKey == group.key) {
                audiobookPlaybackManager.stop()
            }
            val res = libraryRepository.deleteAudiobookGroup(group)
            res.fold(
                onSuccess = {
                    eventsChannel.send(LibraryEvent.ShowMessage("Audiolibro eliminado"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al eliminar: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun syncWithWebDav(silent: Boolean = false) {
        viewModelScope.launch {
            syncingFlow.value = true
            errorMessageFlow.value = null
            val currentFilter = viewFilterFlow.value
            when (currentFilter) {
                LibraryViewFilter.AUDIOBOOKS -> {
                    val res = libraryRepository.syncAudiobooksWithWebDav()
                    syncingFlow.value = false
                    res.fold(
                        onSuccess = { count ->
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("Audiolibros sincronizados: $count"))
                            }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "No se pudo conectar al servidor WebDAV"
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("WebDAV: $msg"))
                            }
                        },
                    )
                }
                LibraryViewFilter.RELATOS -> {
                    val res = libraryRepository.syncRelatosWithWebDav()
                    syncingFlow.value = false
                    res.fold(
                        onSuccess = { count ->
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("Relatos sincronizados: $count"))
                            }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "No se pudo conectar al servidor WebDAV"
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("WebDAV: $msg"))
                            }
                        },
                    )
                }
                LibraryViewFilter.MAIN, LibraryViewFilter.SAVED -> {
                    val isSaved = currentFilter == LibraryViewFilter.SAVED
                    val res = libraryRepository.syncWithWebDav(isSaved)
                    if (!isSaved) {
                        runCatching { libraryRepository.syncAudiobooksWithWebDav() }
                        runCatching { libraryRepository.syncRelatosWithWebDav() }
                    }
                    syncingFlow.value = false
                    res.fold(
                        onSuccess = { count ->
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("Sincronizado: $count archivos"))
                            }
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "No se pudo conectar al servidor WebDAV"
                            if (!silent) {
                                eventsChannel.send(LibraryEvent.ShowMessage("WebDAV: $msg"))
                            } else if (uiState.value.allBooksCount == 0) {
                                errorMessageFlow.value = msg
                            }
                        },
                    )
                }
            }
        }
    }

    // --- Relatos y recorte web a Markdown (Markdownr) ---

    fun handleSharedIncomingPayload(payload: SharedIncomingPayload) {
        if (payload.streamItems.isNotEmpty()) {
            viewModelScope.launch {
                val audioUris = mutableListOf<Uri>()
                val documentItems = mutableListOf<Pair<Uri, String?>>()

                payload.streamItems.forEach { item ->
                    val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return@forEach
                    if (libraryRepository.isAudioUri(uri, item.mimeType)) {
                        audioUris.add(uri)
                    } else {
                        documentItems.add(uri to item.mimeType)
                    }
                }

                if (documentItems.isNotEmpty()) {
                    savedStateHandle[KEY_VIEW_FILTER] = LibraryViewFilter.MAIN.name
                    viewFilterFlow.value = LibraryViewFilter.MAIN
                } else if (audioUris.isNotEmpty()) {
                    savedStateHandle[KEY_VIEW_FILTER] = LibraryViewFilter.AUDIOBOOKS.name
                    viewFilterFlow.value = LibraryViewFilter.AUDIOBOOKS
                }

                syncingFlow.value = true
                eventsChannel.send(LibraryEvent.ShowMessage("Importando archivo compartido..."))

                val importedBooks = mutableListOf<BookItem>()
                val importedRelatos = mutableListOf<RelatoItem>()
                val errorMessages = mutableListOf<String>()

                documentItems.forEach { (uri, mimeType) ->
                    libraryRepository.importSharedFileFromUri(uri, mimeType).fold(
                        onSuccess = { outcome ->
                            when (outcome) {
                                is SharedImportOutcome.Book -> importedBooks.add(outcome.book)
                                is SharedImportOutcome.Relato -> importedRelatos.add(outcome.relato)
                            }
                        },
                        onFailure = { err ->
                            errorMessages.add(err.localizedMessage ?: "Formato no compatible")
                        },
                    )
                }

                var importedAudiobookTitle: String? = null
                if (audioUris.isNotEmpty()) {
                    libraryRepository.importAudiobookFiles(audioUris).fold(
                        onSuccess = { group -> importedAudiobookTitle = group.title },
                        onFailure = { err ->
                            errorMessages.add(err.localizedMessage ?: "Error al importar audio")
                        },
                    )
                }

                syncingFlow.value = false

                when {
                    importedBooks.size == 1 &&
                        importedRelatos.isEmpty() &&
                        importedAudiobookTitle == null &&
                        errorMessages.isEmpty() -> {
                        val book = importedBooks.first()
                        eventsChannel.send(LibraryEvent.ShowMessage("Importado y subido: ${book.fileName}"))
                        eventsChannel.send(LibraryEvent.OpenBook(book))
                    }
                    importedRelatos.size == 1 &&
                        importedBooks.isEmpty() &&
                        importedAudiobookTitle == null &&
                        errorMessages.isEmpty() -> {
                        val relato = importedRelatos.first()
                        savedStateHandle[KEY_VIEW_FILTER] = LibraryViewFilter.RELATOS.name
                        viewFilterFlow.value = LibraryViewFilter.RELATOS
                        eventsChannel.send(LibraryEvent.ShowMessage("Relato importado: ${relato.title}"))
                        eventsChannel.send(LibraryEvent.OpenRelato(relato))
                    }
                    importedAudiobookTitle != null &&
                        importedBooks.isEmpty() &&
                        importedRelatos.isEmpty() &&
                        errorMessages.isEmpty() -> {
                        eventsChannel.send(LibraryEvent.ShowMessage("Audiolibro añadido: $importedAudiobookTitle"))
                    }
                    importedBooks.isNotEmpty() || importedRelatos.isNotEmpty() || importedAudiobookTitle != null -> {
                        val totalOk = importedBooks.size + importedRelatos.size +
                            if (importedAudiobookTitle != null) 1 else 0
                        val suffix = if (errorMessages.isNotEmpty()) " (${errorMessages.size} con error)" else ""
                        eventsChannel.send(LibraryEvent.ShowMessage("Importados $totalOk elementos$suffix"))
                        if (importedBooks.size == 1 && importedRelatos.isEmpty() && importedAudiobookTitle == null) {
                            eventsChannel.send(LibraryEvent.OpenBook(importedBooks.first()))
                        }
                    }
                    errorMessages.isNotEmpty() -> {
                        eventsChannel.send(
                            LibraryEvent.ShowMessage("No se pudo importar: ${errorMessages.first()}"),
                        )
                    }
                }
            }
        } else if (payload.text.isNotBlank()) {
            handleSharedIncomingText(
                rawText = payload.text,
                subjectHint = payload.subject,
            )
        }
    }

    fun handleSharedIncomingText(rawText: String, subjectHint: String? = null) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        val urlRegex = Regex("""https?://[^\s<>"'\)]+""", RegexOption.IGNORE_CASE)
        val matchedUrl = urlRegex.find(trimmed)?.value?.trimEnd('.', ',', ';', ')')

        savedStateHandle[KEY_VIEW_FILTER] = LibraryViewFilter.RELATOS.name
        viewFilterFlow.value = LibraryViewFilter.RELATOS

        if (matchedUrl != null) {
            openWebClipperDialog(initialUrl = matchedUrl)
            fetchWebUrl()
        } else {
            openCreateRelatoDialog(
                initialTitle = subjectHint?.trim().orEmpty(),
                initialBody = trimmed,
            )
        }
    }

    fun openCreateRelatoDialog(initialTitle: String = "", initialBody: String = "") {
        editingRelatoFlow.value = null
        createRelatoPrefillFlow.value = initialTitle to initialBody
        showCreateRelatoFlow.value = true
    }

    fun openEditRelatoDialog(relato: RelatoItem) {
        viewModelScope.launch {
            val res = libraryRepository.readRelatoContent(relato)
            res.fold(
                onSuccess = { content ->
                    editingRelatoFlow.value = relato
                    createRelatoPrefillFlow.value = relato.title to content
                    showCreateRelatoFlow.value = true
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("No se pudo abrir el relato: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun dismissCreateRelatoDialog() {
        showCreateRelatoFlow.value = false
        editingRelatoFlow.value = null
    }

    fun saveRelatoFromDialog(
        title: String,
        markdownContent: String,
        existingFileName: String?,
        folderPath: String = "",
    ) {
        viewModelScope.launch {
            showCreateRelatoFlow.value = false
            editingRelatoFlow.value = null
            syncingFlow.value = true
            val res = libraryRepository.saveRelatoMarkdown(
                title = title,
                markdownContent = markdownContent,
                existingFileName = existingFileName,
                folderPath = folderPath,
            )
            syncingFlow.value = false
            res.fold(
                onSuccess = { saved ->
                    eventsChannel.send(LibraryEvent.ShowMessage("Relato guardado: ${saved.fileName}"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al guardar relato: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun selectRelatoFolderFilter(folderPath: String?) {
        selectedRelatoFolderFlow.value = folderPath
    }

    fun createRelatoFolder(name: String) {
        viewModelScope.launch {
            val res = libraryRepository.createRelatoFolder(name)
            res.fold(
                onSuccess = { folder ->
                    eventsChannel.send(LibraryEvent.ShowMessage("Carpeta creada: ${folder.name}"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("No se pudo crear la carpeta: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun requestMoveRelatoToFolder(relato: RelatoItem) {
        movingRelatoTargetFlow.value = relato
    }

    fun dismissMoveRelatoDialog() {
        movingRelatoTargetFlow.value = null
    }

    fun confirmMoveRelatoToFolder(relato: RelatoItem, targetFolderPath: String) {
        movingRelatoTargetFlow.value = null
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.moveRelatoToFolder(relato, targetFolderPath)
            syncingFlow.value = false
            res.fold(
                onSuccess = { moved ->
                    val destLabel = moved.folderPath.ifBlank { "Principal" }
                    eventsChannel.send(LibraryEvent.ShowMessage("Relato movido a $destLabel"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al mover relato: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun performRelatoRecursiveSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            clearRelatoSearchResults()
            return
        }
        viewModelScope.launch {
            isSearchingRelatosFlow.value = true
            activeRelatoSearchQueryFlow.value = trimmed
            val includeHidden = settingsRepository.vaultUnlockedFlow.value
            val res = libraryRepository.searchRelatosRecursive(trimmed, includeHidden)
            isSearchingRelatosFlow.value = false
            res.fold(
                onSuccess = { hits ->
                    relatoSearchResultsFlow.value = hits
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error buscando relatos: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun openCachedRelatoSearch(historyItem: RelatoSearchHistoryItem) {
        activeRelatoSearchQueryFlow.value = historyItem.query
        relatoSearchResultsFlow.value = historyItem.results
    }

    fun clearRelatoSearchResults() {
        activeRelatoSearchQueryFlow.value = ""
        relatoSearchResultsFlow.value = null
    }

    fun deleteRelatoSearchHistory(query: String) {
        viewModelScope.launch {
            libraryRepository.deleteRelatoSearchHistory(query)
        }
    }

    fun clearRelatoSearchHistory() {
        viewModelScope.launch {
            libraryRepository.clearRelatoSearchHistory()
        }
    }

    fun openRelatoByFileName(fileName: String) {
        val matched = latestAllRelatos.firstOrNull { it.fileName == fileName }
            ?: uiState.value.relatos.firstOrNull { it.fileName == fileName }
        if (matched != null) {
            openRelato(matched)
        } else {
            viewModelScope.launch {
                eventsChannel.send(LibraryEvent.ShowMessage("Relato no encontrado localmente"))
            }
        }
    }

    fun openVaultDialog() {
        showVaultDialogFlow.value = true
    }

    fun dismissVaultDialog() {
        showVaultDialogFlow.value = false
    }

    fun unlockVault(password: String) {
        viewModelScope.launch {
            val ok = settingsRepository.verifyAndUnlockVault(password)
            if (ok) {
                showVaultDialogFlow.value = false
                eventsChannel.send(LibraryEvent.ShowMessage("Contenido oculto desbloqueado"))
            } else {
                eventsChannel.send(LibraryEvent.ShowMessage("Contraseña incorrecta"))
            }
        }
    }

    fun setVaultPassword(newPassword: String) {
        if (newPassword.trim().length < 3) {
            viewModelScope.launch {
                eventsChannel.send(LibraryEvent.ShowMessage("Usa al menos 3 caracteres para la contraseña"))
            }
            return
        }
        viewModelScope.launch {
            settingsRepository.setVaultPassword(newPassword)
            showVaultDialogFlow.value = false
            eventsChannel.send(LibraryEvent.ShowMessage("Contraseña de ocultos configurada"))
        }
    }

    fun clearVaultPassword() {
        viewModelScope.launch {
            settingsRepository.setVaultPassword(null)
            showVaultDialogFlow.value = false
            eventsChannel.send(LibraryEvent.ShowMessage("Contraseña de ocultos eliminada"))
        }
    }

    fun lockVault() {
        settingsRepository.lockVault()
        showVaultDialogFlow.value = false
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShowMessage("Contenido oculto bloqueado"))
        }
    }

    fun toggleBookHidden(book: BookItem) {
        viewModelScope.launch {
            val newHidden = !book.isHidden
            libraryRepository.setItemHidden(
                itemKey = "book:${book.fileName}",
                itemType = "BOOK",
                title = book.fileName.substringBeforeLast('.'),
                hidden = newHidden,
            )
            eventsChannel.send(
                LibraryEvent.ShowMessage(if (newHidden) "Libro ocultado" else "Libro visible en biblioteca"),
            )
        }
    }

    fun toggleAudiobookHidden(group: AudiobookGroup) {
        viewModelScope.launch {
            val newHidden = !group.isHidden
            libraryRepository.setItemHidden(
                itemKey = "audiobook:${group.key}",
                itemType = "AUDIOBOOK",
                title = group.title,
                hidden = newHidden,
            )
            eventsChannel.send(
                LibraryEvent.ShowMessage(if (newHidden) "Audiolibro ocultado" else "Audiolibro visible"),
            )
        }
    }

    fun toggleRelatoHidden(relato: RelatoItem) {
        viewModelScope.launch {
            val newHidden = !relato.isHidden
            libraryRepository.setItemHidden(
                itemKey = "relato:${relato.fileName}",
                itemType = "RELATO",
                title = relato.title,
                hidden = newHidden,
            )
            eventsChannel.send(
                LibraryEvent.ShowMessage(if (newHidden) "Relato ocultado" else "Relato visible"),
            )
        }
    }

    fun openRelato(relato: RelatoItem) {
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.OpenRelato(relato))
        }
    }

    fun shareRelato(relato: RelatoItem) {
        viewModelScope.launch {
            val res = libraryRepository.readRelatoContent(relato)
            res.fold(
                onSuccess = { content ->
                    eventsChannel.send(LibraryEvent.ShareMarkdownText(relato.title, content))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("No se pudo leer el relato: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun deleteRelato(relato: RelatoItem) {
        viewModelScope.launch {
            val res = libraryRepository.deleteRelato(relato)
            res.fold(
                onSuccess = {
                    eventsChannel.send(LibraryEvent.ShowMessage("Relato eliminado"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al eliminar relato: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun openWebClipperDialog(initialUrl: String = "") {
        showCreateRelatoFlow.value = false
        val savedOpts = uiState.value.settings.webClipOptions
        val defaultFolder = selectedRelatoFolderFlow.value?.takeIf { it.isNotBlank() }.orEmpty()
        webClipStateFlow.value = WebClipUiState(
            isVisible = true,
            urlInput = initialUrl,
            options = savedOpts,
            selectedFolderPath = defaultFolder,
        )
    }

    fun setWebClipFolder(folderPath: String) {
        webClipStateFlow.update { it.copy(selectedFolderPath = folderPath) }
    }

    fun dismissWebClipperDialog() {
        webClipStateFlow.update { it.copy(isVisible = false, isLoading = false, errorMessage = null) }
    }

    fun updateWebClipUrl(url: String) {
        webClipStateFlow.update { it.copy(urlInput = url, errorMessage = null) }
    }

    fun fetchWebUrl() {
        val rawUrl = webClipStateFlow.value.urlInput.trim()
        if (rawUrl.isBlank()) return
        viewModelScope.launch {
            val opts = uiState.value.settings.webClipOptions
            webClipStateFlow.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    options = opts,
                    isUserEdited = false,
                )
            }
            val result = libraryRepository.clipWebUrlToArticle(rawUrl)
            result.fold(
                onSuccess = { article ->
                    val currentOpts = webClipStateFlow.value.options
                    val md = article.assembleMarkdown(currentOpts)
                    webClipStateFlow.update {
                        it.copy(
                            isLoading = false,
                            urlInput = article.url,
                            article = article,
                            editedMarkdown = md,
                            isUserEdited = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    webClipStateFlow.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "No se pudo convertir la página: ${err.localizedMessage ?: "Error de red"}",
                        )
                    }
                },
            )
        }
    }

    fun updateWebClipOption(options: WebClipOptions) {
        viewModelScope.launch {
            settingsRepository.updateWebClipOptions(options)
        }
        webClipStateFlow.update { current ->
            val article = current.article
            val updatedMd = if (article != null && !current.isUserEdited) {
                article.assembleMarkdown(options)
            } else {
                current.editedMarkdown
            }
            current.copy(options = options, editedMarkdown = updatedMd)
        }
    }

    fun toggleWebClipPreview(showPreview: Boolean) {
        webClipStateFlow.update { it.copy(showPreview = showPreview) }
    }

    fun updateEditedMarkdown(markdown: String) {
        webClipStateFlow.update { it.copy(editedMarkdown = markdown, isUserEdited = true) }
    }

    fun saveClippedArticleToRelatos() {
        val clip = webClipStateFlow.value
        val md = clip.editedMarkdown.trim()
        if (md.isBlank()) return
        val title = clip.article?.title?.takeIf { it.isNotBlank() }
            ?: "Artículo web"
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.saveRelatoMarkdown(
                title = title,
                markdownContent = md,
                sourceUrl = clip.article?.url,
                author = clip.article?.author,
                excerpt = clip.article?.excerpt,
                folderPath = clip.selectedFolderPath,
            )
            syncingFlow.value = false
            res.fold(
                onSuccess = { saved ->
                    webClipStateFlow.update { it.copy(isVisible = false) }
                    savedStateHandle[KEY_VIEW_FILTER] = LibraryViewFilter.RELATOS.name
                    viewFilterFlow.value = LibraryViewFilter.RELATOS
                    eventsChannel.send(LibraryEvent.ShowMessage("Guardado en Relatos: ${saved.fileName}"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al guardar en Relatos: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun shareClippedMarkdown() {
        val clip = webClipStateFlow.value
        val md = clip.editedMarkdown
        if (md.isBlank()) return
        val title = clip.article?.title ?: "Artículo Markdown"
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShareMarkdownText(title, md))
        }
    }

    fun copyClippedMarkdown() {
        val md = webClipStateFlow.value.editedMarkdown
        if (md.isBlank()) return
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.CopyMarkdownText(md))
        }
    }

    fun onBookVisibleForCover(book: BookItem) {
        if (!book.localCoverPath.isNullOrBlank()) return
        if (!requestedCoverExtractions.add(book.fileName)) return
        viewModelScope.launch {
            libraryRepository.ensureCoverCached(book)
        }
    }

    fun refreshCovers() {
        viewModelScope.launch {
            syncingFlow.value = true
            eventsChannel.send(LibraryEvent.ShowMessage("Actualizando portadas..."))
            val isSaved = viewFilterFlow.value == LibraryViewFilter.SAVED
            val res = libraryRepository.refreshAllCovers(isSaved)
            syncingFlow.value = false
            res.fold(
                onSuccess = { count ->
                    eventsChannel.send(LibraryEvent.ShowMessage("Portadas actualizadas: $count"))
                },
                onFailure = { err ->
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error portadas: ${err.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun onBookClick(book: BookItem) {
        if (selectionModeFlow.value) {
            toggleBookSelected(book.fileName)
        } else {
            viewModelScope.launch {
                val prepared = if (book.isSaved) {
                    eventsChannel.send(LibraryEvent.ShowMessage("Moviendo a Biblioteca y abriendo..."))
                    libraryRepository.restoreAndPrepareBook(book).getOrElse { book }
                } else {
                    book
                }
                eventsChannel.send(LibraryEvent.OpenBook(prepared))
            }
        }
    }

    fun onBookLongPress(book: BookItem) {
        if (!selectionModeFlow.value) {
            selectionModeFlow.value = true
        }
        toggleBookSelected(book.fileName)
    }

    fun enterSelectionMode() {
        selectionModeFlow.value = true
        selectedFilesFlow.value = emptySet()
    }

    fun exitSelectionMode() {
        selectionModeFlow.value = false
        selectedFilesFlow.value = emptySet()
    }

    private fun toggleBookSelected(fileName: String) {
        selectedFilesFlow.update { current ->
            if (fileName in current) current - fileName else current + fileName
        }
    }

    fun toggleFavorite(book: BookItem) {
        viewModelScope.launch {
            libraryRepository.toggleFavorite(book.fileName)
        }
    }

    fun requestDownloadToDevice(book: BookItem) {
        pendingExportBook = book
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.RequestExportUri(book))
        }
    }

    fun exportBookToUri(uri: Uri) {
        val targetBook = pendingExportBook ?: return
        pendingExportBook = null
        viewModelScope.launch {
            eventsChannel.send(LibraryEvent.ShowMessage("Descargando archivo..."))
            val res = libraryRepository.exportBookToUri(targetBook, uri)
            res.fold(
                onSuccess = { eventsChannel.send(LibraryEvent.ShowMessage("Archivo guardado")) },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al guardar: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun importFileFromUri(uri: Uri) {
        viewModelScope.launch {
            syncingFlow.value = true
            eventsChannel.send(LibraryEvent.ShowMessage("Importando libro..."))
            val res = libraryRepository.importBookFromUri(uri)
            syncingFlow.value = false
            res.fold(
                onSuccess = {
                    eventsChannel.send(LibraryEvent.ShowMessage("Importado: ${it.fileName}"))
                },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al importar: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun deleteSelectedBooks() {
        val selectedNames = selectedFilesFlow.value
        if (selectedNames.isEmpty()) return
        val targets = uiState.value.sections.flatMap { it.books }
            .distinctBy { it.fileName }
            .filter { it.fileName in selectedNames }
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.deleteBooks(targets)
            syncingFlow.value = false
            exitSelectionMode()
            res.fold(
                onSuccess = { eventsChannel.send(LibraryEvent.ShowMessage("Libros eliminados")) },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al eliminar: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun deleteSingleBook(book: BookItem) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.deleteBooks(listOf(book))
            syncingFlow.value = false
            res.fold(
                onSuccess = { eventsChannel.send(LibraryEvent.ShowMessage("Libro eliminado")) },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al eliminar: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun moveSelectedToSaved() {
        val selectedNames = selectedFilesFlow.value
        if (selectedNames.isEmpty()) return
        val targets = uiState.value.sections.flatMap { it.books }
            .distinctBy { it.fileName }
            .filter { it.fileName in selectedNames }
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.moveBooksToSaved(targets)
            syncingFlow.value = false
            exitSelectionMode()
            res.fold(
                onSuccess = { eventsChannel.send(LibraryEvent.ShowMessage("Movido a Guardados")) },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al mover: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    fun moveSingleToSaved(book: BookItem) {
        viewModelScope.launch {
            syncingFlow.value = true
            val res = libraryRepository.moveBooksToSaved(listOf(book))
            syncingFlow.value = false
            res.fold(
                onSuccess = { eventsChannel.send(LibraryEvent.ShowMessage("Movido a Guardados")) },
                onFailure = {
                    eventsChannel.send(
                        LibraryEvent.ShowMessage("Error al mover: ${it.localizedMessage}"),
                    )
                },
            )
        }
    }

    private fun buildSections(
        books: List<BookItem>,
        filter: LibraryViewFilter,
    ): List<BookSection> {
        if (books.isEmpty()) return emptyList()
        if (filter == LibraryViewFilter.SAVED) {
            return listOf(BookSection(id = "saved", title = "Guardados", books = books))
        }

        val sections = mutableListOf<BookSection>()
        val favorites = books.filter { it.isFavorite }
        if (favorites.isNotEmpty()) {
            sections.add(BookSection("favorites", "Favoritos", favorites))
        }

        val inProgress = books.filter { it.progress > 0.01f && !it.isFavorite }
        if (inProgress.isNotEmpty()) {
            sections.add(BookSection("reading", "Leyendo ahora", inProgress))
        }

        val epubs = books.filter { it.format == BookFormat.EPUB }
        if (epubs.isNotEmpty()) {
            sections.add(BookSection("epub", "Libros EPUB", epubs))
        }

        val pdfs = books.filter { it.format == BookFormat.PDF }
        if (pdfs.isNotEmpty()) {
            sections.add(BookSection("pdf", "Documentos PDF", pdfs))
        }

        val comics = books.filter { it.format == BookFormat.CBZ || it.format == BookFormat.CBR }
        if (comics.isNotEmpty()) {
            sections.add(BookSection("comics", "Cómics", comics))
        }

        if (sections.isEmpty()) {
            sections.add(BookSection("all", "Biblioteca", books))
        }
        return sections
    }

    private data class MetaFlags(
        val viewFilter: LibraryViewFilter,
        val searchQuery: String,
        val selectionMode: Boolean,
        val selectedFileNames: Set<String>,
        val isSyncing: Boolean,
    )

    private data class DialogFlags(
        val showWebDavDialog: Boolean,
        val isTestingWebDav: Boolean,
        val webDavTestStatus: String?,
        val errorMessage: String?,
        val showAudioSettingsDialog: Boolean,
        val showTimerOverlay: Boolean,
        val exportTargetBook: BookItem?,
    )

    private data class AudioBundle(
        val audios: List<ExportedAudioItem>,
        val exportState: AudioExportState,
        val playbackState: GlobalTtsPlaybackState,
        val ttsSessionState: TtsActiveSessionState,
        val audiobooks: List<AudiobookGroup>,
        val audiobookPlayback: AudiobookPlaybackState,
    )

    private data class RelatosCoreBundle(
        val relatos: List<RelatoItem>,
        val folders: List<RelatoFolder>,
        val showCreateDialog: Boolean,
        val editingRelato: RelatoItem?,
        val initialTitle: String,
        val initialBody: String,
    )

    private data class RelatosSearchBundle(
        val selectedFolderPath: String?,
        val history: List<RelatoSearchHistoryItem>,
        val results: List<RelatoSearchHit>?,
        val activeQuery: String,
        val isSearching: Boolean,
    )

    private data class RelatosVaultBundle(
        val core: RelatosCoreBundle,
        val search: RelatosSearchBundle,
        val webClipState: WebClipUiState,
        val movingRelatoTarget: RelatoItem?,
        val vaultUnlocked: Boolean,
        val showVaultDialog: Boolean,
    )

    companion object {
        private const val KEY_VIEW_FILTER = "view_filter"
        private const val KEY_SEARCH = "search_query"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LibraryViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    libraryRepository = container.libraryRepository,
                    settingsRepository = container.settingsRepository,
                    ttsPlaybackCoordinator = container.ttsPlaybackCoordinator,
                    ttsReaderSessionManager = container.ttsReaderSessionManager,
                    audioExportCoordinator = container.audioExportCoordinator,
                    audiobookPlaybackManager = container.audiobookPlaybackManager,
                )
            }
        }
    }
}

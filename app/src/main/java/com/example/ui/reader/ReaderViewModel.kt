package com.example.ui.reader

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.audio.AudioExportCoordinator
import com.example.data.local.SettingsRepository
import com.example.data.local.TtsPreferencesStore
import com.example.data.local.WdReaderDatabase
import com.example.data.markdown.MarkdownParser
import com.example.data.model.AudioExportFormat
import com.example.data.model.BookFormat
import com.example.data.model.BookItem
import com.example.data.model.BookmarkItem
import com.example.data.model.ReaderTextAlign
import com.example.data.model.ReadingSessionSource
import com.example.data.model.TimelineEventType
import com.example.data.model.TtsHistoryItem
import com.example.data.reader.ComicEngine
import com.example.data.reader.EpubBlock
import com.example.data.reader.EpubBookMetadata
import com.example.data.reader.EpubEngine
import com.example.data.reader.PdfEngine
import com.example.data.reader.ReaderPageSlicer
import com.example.data.reader.ReaderSearchHit
import com.example.data.reader.TocEntry
import com.example.data.repository.LibraryRepository
import com.example.data.tts.ReaderTtsController
import com.example.data.tts.TtsPlaybackCoordinator
import com.example.data.tts.TtsPlaybackRequest
import com.example.data.tts.TtsReaderSessionManager
import com.example.data.tts.TtsTextProcessor
import com.example.data.util.TextSearchUtils
import com.example.di.AppContainer
import com.example.di.DispatcherProvider
import com.example.ui.audio.AudioExportScope
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderPaperTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ReaderViewModel(
    private val fileName: String,
    private val remoteHref: String,
    private val isSaved: Boolean,
    private val appContainer: AppContainer,
    private val isRelato: Boolean = false,
) : ViewModel() {

    private val libraryRepository: LibraryRepository = appContainer.libraryRepository
    private val settingsRepository: SettingsRepository = appContainer.settingsRepository
    private val database: WdReaderDatabase = appContainer.database
    private val dispatchers: DispatcherProvider = appContainer.dispatchers
    private val ttsController: ReaderTtsController = appContainer.ttsController
    private val ttsPreferencesStore: TtsPreferencesStore = appContainer.ttsPreferencesStore
    private val ttsPlaybackCoordinator: TtsPlaybackCoordinator = appContainer.ttsPlaybackCoordinator
    private val ttsSessionManager: TtsReaderSessionManager = appContainer.ttsReaderSessionManager
    private val audioExportCoordinator: AudioExportCoordinator = appContainer.audioExportCoordinator

    private var currentFileName: String = fileName
    private var currentRemoteHref: String = remoteHref
    private var isViewingRelato: Boolean = isRelato || BookFormat.fromFileName(fileName) == BookFormat.MARKDOWN
    private val currentFileNameFlow = MutableStateFlow(fileName)
    private var currentLocalFile: File? = null

    private val _uiState = MutableStateFlow(
        ReaderUiState(
            fileName = fileName,
            format = BookFormat.fromFileName(fileName),
        ),
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val eventsChannel = Channel<ReaderEvent>(Channel.BUFFERED)
    val events: Flow<ReaderEvent> = eventsChannel.receiveAsFlow()

    private var epubEngine: EpubEngine? = null
    private var epubMeta: EpubBookMetadata? = null
    private var epubChapterSlices: List<EpubPageContent> = emptyList()
    private var epubWordCountsPerChapter: List<Int> = emptyList()
    private var markdownChapters: List<List<EpubBlock>> = emptyList()
    private var markdownSourceUrl: String? = null
    private var currentChapterIndex = 0
    private var currentSubPageIndex = 0

    // Último cursor TTS observado para sincronizar paso de página visual si el usuario estaba siguiendo la lectura
    private var lastObservedTtsCursor: Triple<String, Int, Int>? = null
    private var isTransitioningContinuousRelato = false

    private var pdfEngine: PdfEngine? = null
    private var pdfPageIndex = 0
    private var pdfPageCount = 1
    private var pdfScale = 1.25f
    private var currentPdfBitmap: Bitmap? = null
    private var pdfWordCountsPerPage: List<Int> = emptyList()

    private var comicEngine: ComicEngine? = null
    private var comicPageIndex = 0
    private var comicPageCount = 1
    private var comicRotation = 0f

    private var remoteSyncDebounceJob: Job? = null
    private var readingActiveStartMs: Long = 0L
    private var wasTimerActive: Boolean = false

    init {
        observePreferences()
        observeTtsPreferences()
        observeBookmarks()
        observeTtsHistory()
        observeTts()
        observePlaybackCoordinator()
        observeAudioExport()
        openBook()
    }

    private fun observePreferences() {
        settingsRepository.settingsFlow
            .onEach { settings ->
                val oldSize = _uiState.value.preferences.fontSizePercent
                _uiState.update {
                    it.copy(
                        preferences = settings.readerPreferences,
                        defaultAudioFormat = settings.defaultAudioFormat,
                    )
                }
                if (oldSize != settings.readerPreferences.fontSizePercent &&
                    ((_uiState.value.format == BookFormat.EPUB && epubEngine != null) ||
                        (_uiState.value.format == BookFormat.MARKDOWN && markdownChapters.isNotEmpty()))
                ) {
                    loadEpubChapter(currentChapterIndex, currentSubPageIndex)
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeTtsPreferences() {
        ttsPreferencesStore.preferences
            .onEach { ttsPrefs ->
                _uiState.update {
                    it.copy(
                        selectedTtsEnginePackage = ttsPrefs.enginePackage,
                        speechRate = ttsPrefs.speechRate,
                        continuousRelatosPlayback = ttsPrefs.continuousRelatosPlayback,
                    )
                }
                ttsController.applyPreferences(ttsPrefs)
                updateRemainingStatsInCoordinator()
            }
            .launchIn(viewModelScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeBookmarks() {
        currentFileNameFlow
            .flatMapLatest { targetName -> libraryRepository.observeBookmarks(targetName) }
            .onEach { list -> _uiState.update { it.copy(bookmarks = list) } }
            .launchIn(viewModelScope)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeTtsHistory() {
        currentFileNameFlow
            .flatMapLatest { targetName -> libraryRepository.observeTtsHistory(targetName) }
            .onEach { list -> _uiState.update { it.copy(ttsHistory = list) } }
            .launchIn(viewModelScope)
    }

    private fun observeTts() {
        ttsController.refreshEngines()
        ttsController.availableEngines
            .onEach { engines -> _uiState.update { it.copy(availableTtsEngines = engines) } }
            .launchIn(viewModelScope)

        ttsSessionManager.messageEvents
            .onEach { msg -> eventsChannel.send(ReaderEvent.ShowMessage(msg)) }
            .launchIn(viewModelScope)

        ttsSessionManager.sessionState
            .onEach { session ->
                // Si el TTS continuo pasó automáticamente al siguiente relato estando el lector abierto
                if (session.isActive &&
                    session.isRelato &&
                    isViewingRelato &&
                    session.fileName.isNotBlank() &&
                    session.fileName != currentFileName &&
                    !isTransitioningContinuousRelato
                ) {
                    isTransitioningContinuousRelato = true
                    flushReadingSession()
                    currentFileName = session.fileName
                    currentRemoteHref = session.remoteHref
                    currentFileNameFlow.value = currentFileName
                    lastObservedTtsCursor = null
                    _uiState.update {
                        it.copy(
                            fileName = session.fileName,
                            format = BookFormat.MARKDOWN,
                            highlightedChapterIndex = null,
                            highlightedPageIndex = null,
                            highlightedSentenceIndex = null,
                        )
                    }
                    viewModelScope.launch {
                        openCurrentBookInternal(resumeSavedLocation = false)
                        readingActiveStartMs = System.currentTimeMillis()
                        isTransitioningContinuousRelato = false
                    }
                    return@onEach
                }

                val isSameBook = session.isActive && session.fileName == currentFileName
                if (isSameBook) {
                    val newCursor = if (session.format == BookFormat.PDF) {
                        Triple(session.fileName, 0, session.pdfPageIndex)
                    } else {
                        Triple(session.fileName, session.chapterIndex, session.subPageIndex)
                    }
                    val prevCursor = lastObservedTtsCursor
                    lastObservedTtsCursor = newCursor

                    // Avanzar/retroceder la página visual automáticamente SOLO si el lector estaba mirando la página TTS previa
                    if (prevCursor != null && prevCursor != newCursor) {
                        val wasFollowingPrev = if (session.format == BookFormat.PDF) {
                            pdfPageIndex == prevCursor.third
                        } else {
                            currentChapterIndex == prevCursor.second && currentSubPageIndex == prevCursor.third
                        }
                        if (wasFollowingPrev) {
                            viewModelScope.launch {
                                when (session.format) {
                                    BookFormat.EPUB, BookFormat.MARKDOWN ->
                                        loadEpubChapter(session.chapterIndex, session.subPageIndex)
                                    BookFormat.PDF -> {
                                        pdfPageIndex = session.pdfPageIndex.coerceIn(0, (pdfPageCount - 1).coerceAtLeast(0))
                                        renderCurrentPdfPage()
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }

                    val activeSentence = session.sentenceIndex
                    _uiState.update { state ->
                        state.copy(
                            isContinuousListening = true,
                            isPaused = session.isPaused,
                            isSpeaking = session.isSpeaking,
                            showFooterPlayer = session.showFooterPlayer,
                            highlightedChapterIndex = if (activeSentence == null || state.format == BookFormat.PDF) null else session.chapterIndex,
                            highlightedPageIndex = if (activeSentence == null) null else if (state.format == BookFormat.PDF) session.pdfPageIndex else session.subPageIndex,
                            highlightedSentenceIndex = activeSentence,
                        )
                    }
                } else {
                    lastObservedTtsCursor = null
                    _uiState.update { state ->
                        state.copy(
                            isContinuousListening = false,
                            isPaused = false,
                            isSpeaking = false,
                            showFooterPlayer = false,
                            highlightedChapterIndex = null,
                            highlightedPageIndex = null,
                            highlightedSentenceIndex = null,
                        )
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observePlaybackCoordinator() {
        ttsPlaybackCoordinator.state
            .onEach { globalState ->
                wasTimerActive = globalState.timerActive
                _uiState.update { state ->
                    val isSameBook = globalState.isActive && globalState.bookFileName == currentFileName
                    state.copy(
                        timerActive = globalState.timerActive,
                        timerRemainingSeconds = globalState.timerRemainingSeconds,
                        showFooterPlayer = if (isSameBook) globalState.showFooterPlayer else state.showFooterPlayer && isSameBook,
                        elapsedListeningSeconds = if (isSameBook) globalState.elapsedSeconds else 0,
                        remainingBookSeconds = if (globalState.remainingBookSeconds > 0 && isSameBook) {
                            globalState.remainingBookSeconds
                        } else {
                            state.remainingBookSeconds
                        },
                        remainingBookWords = if (globalState.remainingWords > 0 && isSameBook) {
                            globalState.remainingWords
                        } else {
                            state.remainingBookWords
                        },
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeAudioExport() {
        audioExportCoordinator.state
            .onEach { exportState ->
                _uiState.update { it.copy(audioExportState = exportState) }
            }
            .launchIn(viewModelScope)
    }

    private fun openBook() {
        viewModelScope.launch {
            openCurrentBookInternal(resumeSavedLocation = true)
        }
    }

    private suspend fun openCurrentBookInternal(resumeSavedLocation: Boolean): Boolean {
        _uiState.update { it.copy(content = ReaderContentState.Loading) }
        val detectedFormat = BookFormat.fromFileName(currentFileName)
        val format = if (isViewingRelato && detectedFormat == BookFormat.UNKNOWN) {
            BookFormat.MARKDOWN
        } else {
            detectedFormat
        }
        if (isViewingRelato && _uiState.value.format != format) {
            _uiState.update { it.copy(format = format) }
        }

        if (isViewingRelato || format == BookFormat.MARKDOWN) {
            isViewingRelato = true
            val relatoEntity = withContext(dispatchers.io) {
                database.bookDao().getRelato(currentFileName)
            }
            val fileResult = libraryRepository.ensureLocalRelatoFile(
                fileName = currentFileName,
                remoteHref = relatoEntity?.remoteHref ?: currentRemoteHref,
            )
            val localFile = fileResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        content = ReaderContentState.Error(
                            "No se pudo abrir el relato: ${err.localizedMessage ?: "Error de red"}",
                        ),
                    )
                }
                return false
            }
            return runCatching {
                currentLocalFile = localFile
                initMarkdown(localFile, if (resumeSavedLocation) relatoEntity?.lastLocation else null)
                true
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        content = ReaderContentState.Error(
                            err.localizedMessage ?: "Error al procesar el relato Markdown",
                        ),
                    )
                }
            }.getOrDefault(false)
        }

        val existingEntity = withContext(dispatchers.io) {
            database.bookDao().getBook(currentFileName)
        }
        val bookItem = BookItem(
            fileName = currentFileName,
            remoteHref = existingEntity?.remoteHref ?: currentRemoteHref,
            format = format,
            isSaved = isSaved,
            progress = existingEntity?.progress ?: 0f,
            isFavorite = existingEntity?.isFavorite ?: false,
            lastReadTs = existingEntity?.lastReadTs ?: 0L,
            lastLocation = existingEntity?.lastLocation,
            lastPage = existingEntity?.lastPage ?: 0,
            zoomPercent = existingEntity?.zoomPercent ?: 100,
            localFilePath = existingEntity?.localFilePath,
            localCoverPath = existingEntity?.localCoverPath,
            remoteCoverUrl = existingEntity?.remoteCoverUrl,
            fileSizeBytes = existingEntity?.fileSizeBytes ?: 0L,
        )

        val fileResult = libraryRepository.ensureLocalBookFile(bookItem)
        val localFile = fileResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    content = ReaderContentState.Error(
                        "No se pudo abrir el archivo: ${err.localizedMessage ?: "Error de red"}",
                    ),
                )
            }
            return false
        }

        currentLocalFile = localFile
        return runCatching {
            when (format) {
                BookFormat.EPUB -> initEpub(localFile, if (resumeSavedLocation) existingEntity?.lastLocation else null)
                BookFormat.PDF -> initPdf(localFile, if (resumeSavedLocation) existingEntity?.lastPage ?: 0 else 0)
                BookFormat.CBZ, BookFormat.CBR -> initComic(localFile, format, if (resumeSavedLocation) existingEntity?.lastPage ?: 0 else 0)
                BookFormat.MARKDOWN -> initMarkdown(localFile, if (resumeSavedLocation) existingEntity?.lastLocation else null)
                BookFormat.UNKNOWN -> error("Formato no compatible")
            }
            true
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    content = ReaderContentState.Error(
                        err.localizedMessage ?: "Error al procesar el archivo",
                    ),
                )
            }
        }.getOrDefault(false)
    }

    private suspend fun initMarkdown(file: File, savedLocation: String?) {
        val parsed = withContext(dispatchers.io) {
            val raw = file.readText(Charsets.UTF_8)
            MarkdownParser.parseForReader(raw, currentFileName.substringBeforeLast('.'))
        }
        epubMeta = parsed.metadata
        markdownChapters = parsed.chaptersBlocks
        epubWordCountsPerChapter = parsed.wordCountsPerChapter
        markdownSourceUrl = parsed.sourceUrl

        val activeTts = ttsSessionManager.sessionState.value
        val (targetChapter, targetSubPage) = if (activeTts.isActive && activeTts.fileName == currentFileName) {
            activeTts.chapterIndex to activeTts.subPageIndex
        } else {
            ReaderPageSlicer.parseEpubLocation(savedLocation)
        }
        currentChapterIndex = targetChapter.coerceIn(0, (parsed.metadata.chapters.size - 1).coerceAtLeast(0))
        currentSubPageIndex = targetSubPage.coerceAtLeast(0)

        _uiState.update { it.copy(tocEntries = parsed.metadata.toc) }
        loadEpubChapter(currentChapterIndex, currentSubPageIndex)
    }

    private suspend fun initEpub(file: File, savedLocation: String?) {
        val engine = EpubEngine(file, dispatchers)
        epubEngine = engine
        val meta = engine.loadMetadata()
        epubMeta = meta
        markdownSourceUrl = null

        val activeTts = ttsSessionManager.sessionState.value
        val (targetChapter, targetSubPage) = if (activeTts.isActive && activeTts.fileName == currentFileName) {
            activeTts.chapterIndex to activeTts.subPageIndex
        } else {
            ReaderPageSlicer.parseEpubLocation(savedLocation)
        }
        currentChapterIndex = targetChapter.coerceIn(0, (meta.chapters.size - 1).coerceAtLeast(0))
        currentSubPageIndex = targetSubPage.coerceAtLeast(0)

        _uiState.update { it.copy(tocEntries = meta.toc) }
        loadEpubChapter(currentChapterIndex, currentSubPageIndex)

        viewModelScope.launch {
            epubWordCountsPerChapter = runCatching { engine.getWordCountsPerChapter() }.getOrDefault(emptyList())
            if (ttsSessionManager.sessionState.value.fileName == currentFileName) {
                ttsSessionManager.updateRemainingContextFromReader(epubWordCounts = epubWordCountsPerChapter)
            }
            updateRemainingStatsInCoordinator()
        }
    }

    private suspend fun computeSlicesForChapter(chapterIdx: Int): Pair<Int, List<EpubPageContent>>? {
        val meta = epubMeta ?: return null
        if (meta.chapters.isEmpty()) return null
        val safeCh = chapterIdx.coerceIn(0, meta.chapters.lastIndex)
        val blocks = if (_uiState.value.format == BookFormat.MARKDOWN) {
            markdownChapters.getOrNull(safeCh).orEmpty()
        } else {
            val engine = epubEngine ?: return null
            engine.loadChapterBlocks(safeCh)
        }
        val fontScale = _uiState.value.preferences.fontSizePercent / 100f
        val slices = withContext(dispatchers.default) {
            ReaderPageSlicer.sliceChapterIntoPages(
                chapterIndex = safeCh,
                chapterTitle = meta.chapters[safeCh].title,
                blocks = blocks,
                fontScale = fontScale,
            )
        }
        return safeCh to slices
    }

    private suspend fun loadEpubChapter(chapterIdx: Int, targetSubPage: Int) {
        val meta = epubMeta ?: return
        if (meta.chapters.isEmpty()) {
            _uiState.update { it.copy(content = ReaderContentState.Error("El documento no contiene secciones")) }
            return
        }

        val (safeCh, slices) = computeSlicesForChapter(chapterIdx) ?: return
        epubChapterSlices = slices
        currentChapterIndex = safeCh
        currentSubPageIndex = if (targetSubPage == Int.MAX_VALUE) {
            slices.lastIndex.coerceAtLeast(0)
        } else {
            targetSubPage.coerceIn(0, slices.lastIndex.coerceAtLeast(0))
        }

        val pageContent = slices[currentSubPageIndex]
        val totalChapters = meta.chapters.size.coerceAtLeast(1)
        val chapterFraction = (currentSubPageIndex + 1).toFloat() / slices.size.coerceAtLeast(1).toFloat()
        val pct = ((safeCh + chapterFraction) / totalChapters.toFloat()).coerceIn(0f, 1f)
        val isLastPageOfBook = safeCh == meta.chapters.lastIndex && currentSubPageIndex == slices.lastIndex

        _uiState.update {
            it.copy(
                content = ReaderContentState.EpubReady(
                    bookTitle = meta.title,
                    currentPage = pageContent,
                    chapters = meta.chapters,
                    sourceUrl = markdownSourceUrl,
                    isLastPageOfBook = isLastPageOfBook,
                    isRelato = isViewingRelato,
                ),
                progressPercent = pct,
            )
        }

        updateRemainingStatsInCoordinator()

        persistProgress(
            progress = pct,
            location = "ch:$currentChapterIndex:pg:$currentSubPageIndex",
            page = currentChapterIndex,
        )
    }

    private suspend fun initPdf(file: File, savedPage: Int) {
        val engine = PdfEngine(appContainer.appContext, file, dispatchers)
        pdfEngine = engine
        pdfPageCount = engine.getPageCount().coerceAtLeast(1)
        val activeTts = ttsSessionManager.sessionState.value
        val targetPage = if (activeTts.isActive && activeTts.fileName == currentFileName) {
            activeTts.pdfPageIndex
        } else {
            savedPage
        }
        pdfPageIndex = targetPage.coerceIn(0, pdfPageCount - 1)

        val toc = (1..pdfPageCount step 10).map { pageNum ->
            TocEntry(
                id = "pdf_$pageNum",
                title = "Página $pageNum",
                href = pageNum.toString(),
                chapterIndex = pageNum - 1,
            )
        }
        _uiState.update { it.copy(tocEntries = toc) }
        renderCurrentPdfPage()

        viewModelScope.launch {
            pdfWordCountsPerPage = runCatching { engine.getWordCountsPerPage() }.getOrDefault(emptyList())
            if (ttsSessionManager.sessionState.value.fileName == currentFileName) {
                ttsSessionManager.updateRemainingContextFromReader(pdfWordCounts = pdfWordCountsPerPage)
            }
            updateRemainingStatsInCoordinator()
        }
    }

    private suspend fun renderCurrentPdfPage() {
        val engine = pdfEngine ?: return
        val bitmap = engine.renderPage(pdfPageIndex, pdfScale)
        currentPdfBitmap?.recycle()
        currentPdfBitmap = bitmap
        val pct = ((pdfPageIndex + 1).toFloat() / pdfPageCount.toFloat()).coerceIn(0f, 1f)
        _uiState.update {
            it.copy(
                content = ReaderContentState.PdfReady(
                    pageBitmap = bitmap,
                    currentPageIndex = pdfPageIndex,
                    totalPages = pdfPageCount,
                    scaleFactor = pdfScale,
                ),
                progressPercent = pct,
            )
        }
        updateRemainingStatsInCoordinator()
        persistProgress(progress = pct, location = null, page = pdfPageIndex)
    }

    private suspend fun initComic(file: File, format: BookFormat, savedPage: Int) {
        val engine = ComicEngine(appContainer.appContext, file, format, dispatchers)
        comicEngine = engine
        comicPageCount = engine.getPageCount().coerceAtLeast(1)
        comicPageIndex = savedPage.coerceIn(0, comicPageCount - 1)
        renderCurrentComicPage()
    }

    private suspend fun renderCurrentComicPage() {
        val engine = comicEngine ?: return
        val pageFile = engine.getPageImageFile(comicPageIndex)
        val pct = ((comicPageIndex + 1).toFloat() / comicPageCount.toFloat()).coerceIn(0f, 1f)
        _uiState.update {
            it.copy(
                content = ReaderContentState.ComicReady(
                    pageFile = pageFile,
                    currentPageIndex = comicPageIndex,
                    totalPages = comicPageCount,
                    rotationDegrees = comicRotation,
                ),
                progressPercent = pct,
            )
        }
        persistProgress(progress = pct, location = null, page = comicPageIndex)
    }

    // Cambiar de página visual NO detiene ni reinicia el TTS activo:
    // permite leer/hojear cualquier página mientras sigue sonando la frase actual.
    fun nextPage() {
        viewModelScope.launch {
            moveToNextVisualPageInternal()
        }
    }

    fun prevPage() {
        viewModelScope.launch {
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> {
                    if (currentSubPageIndex > 0) {
                        loadEpubChapter(currentChapterIndex, currentSubPageIndex - 1)
                    } else if (currentChapterIndex > 0) {
                        loadEpubChapter(currentChapterIndex - 1, Int.MAX_VALUE)
                    }
                }
                BookFormat.PDF -> {
                    if (pdfPageIndex > 0) {
                        pdfPageIndex--
                        renderCurrentPdfPage()
                    }
                }
                BookFormat.CBZ, BookFormat.CBR -> {
                    if (comicPageIndex > 0) {
                        comicPageIndex--
                        renderCurrentComicPage()
                    }
                }
                BookFormat.UNKNOWN -> Unit
            }
        }
    }

    private suspend fun moveToNextVisualPageInternal(): Boolean {
        return when (_uiState.value.format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val totalChapters = epubMeta?.chapters?.size ?: 0
                if (currentSubPageIndex < epubChapterSlices.lastIndex) {
                    loadEpubChapter(currentChapterIndex, currentSubPageIndex + 1)
                    true
                } else if (currentChapterIndex < totalChapters - 1) {
                    loadEpubChapter(currentChapterIndex + 1, 0)
                    true
                } else false
            }
            BookFormat.PDF -> {
                if (pdfPageIndex < pdfPageCount - 1) {
                    pdfPageIndex++
                    renderCurrentPdfPage()
                    true
                } else false
            }
            BookFormat.CBZ, BookFormat.CBR -> {
                if (comicPageIndex < comicPageCount - 1) {
                    comicPageIndex++
                    renderCurrentComicPage()
                    true
                } else false
            }
            BookFormat.UNKNOWN -> false
        }
    }

    fun nextSentence() {
        if (!_uiState.value.isContinuousListening) {
            nextPage()
            return
        }
        ttsSessionManager.nextSentence()
    }

    fun prevSentence() {
        if (!_uiState.value.isContinuousListening) {
            prevPage()
            return
        }
        ttsSessionManager.prevSentence()
    }

    fun speakFromSentenceInCurrentPage(sentenceIndex: Int) {
        viewModelScope.launch {
            val format = _uiState.value.format
            if (format != BookFormat.EPUB && format != BookFormat.MARKDOWN) return@launch
            ttsSessionManager.startPlayback(
                buildTtsPlaybackRequest(
                    startSentenceIndex = sentenceIndex.coerceAtLeast(0),
                    showFooter = _uiState.value.showFooterPlayer,
                    fromSentenceTap = true,
                ),
            )
        }
    }

    private fun buildTtsPlaybackRequest(
        startSentenceIndex: Int = 0,
        showFooter: Boolean = _uiState.value.showFooterPlayer,
        fromSentenceTap: Boolean = false,
    ): TtsPlaybackRequest = TtsPlaybackRequest(
        fileName = currentFileName,
        remoteHref = currentRemoteHref,
        isSaved = isSaved,
        isRelato = isViewingRelato,
        format = _uiState.value.format,
        bookTitle = currentBookDisplayTitle(),
        localFile = currentLocalFile,
        epubMeta = epubMeta,
        markdownChapters = markdownChapters,
        epubWordCountsPerChapter = epubWordCountsPerChapter,
        pdfPageCount = pdfPageCount,
        pdfWordCountsPerPage = pdfWordCountsPerPage,
        startChapterIndex = currentChapterIndex,
        startSubPageIndex = currentSubPageIndex,
        startPdfPageIndex = pdfPageIndex,
        startSentenceIndex = startSentenceIndex,
        fontScale = _uiState.value.preferences.fontSizePercent / 100f,
        progressPercent = _uiState.value.progressPercent,
        showFooter = showFooter,
        fromSentenceTap = fromSentenceTap,
    )

    fun toggleBarsVisible() {
        _uiState.update { it.copy(uiBarsVisible = !it.uiBarsVisible, showAaPopover = false) }
    }

    fun toggleAaPopover() {
        _uiState.update { it.copy(showAaPopover = !it.showAaPopover) }
    }

    fun dismissAaPopover() {
        _uiState.update { it.copy(showAaPopover = false) }
    }

    fun openSheet(sheet: ReaderSheetType) {
        if (sheet == ReaderSheetType.APPEARANCE) {
            ttsController.refreshEngines()
        }
        _uiState.update { it.copy(activeSheet = sheet, showAaPopover = false) }
    }

    fun closeSheet() {
        _uiState.update { it.copy(activeSheet = ReaderSheetType.NONE) }
    }

    fun zoom(deltaSteps: Int) {
        when (_uiState.value.format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                viewModelScope.launch {
                    settingsRepository.updateReaderPreferences { prefs ->
                        val next = (prefs.fontSizePercent + deltaSteps * 10).coerceIn(60, 200)
                        prefs.copy(fontSizePercent = next)
                    }
                }
            }
            BookFormat.PDF -> {
                pdfScale = (pdfScale + deltaSteps * 0.25f).coerceIn(0.75f, 2.5f)
                viewModelScope.launch { renderCurrentPdfPage() }
            }
            else -> Unit
        }
    }

    fun rotateComic90() {
        if (_uiState.value.format != BookFormat.CBZ && _uiState.value.format != BookFormat.CBR) return
        comicRotation = (comicRotation + 90f) % 360f
        _uiState.update { state ->
            val current = state.content as? ReaderContentState.ComicReady ?: return@update state
            state.copy(content = current.copy(rotationDegrees = comicRotation))
        }
    }

    fun updatePaperTheme(theme: ReaderPaperTheme) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(paperTheme = theme) }
        }
    }

    fun updateFontOption(font: ReaderFontOption) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(fontOption = font) }
        }
    }

    fun updateTextAlign(align: ReaderTextAlign) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(textAlign = align) }
        }
    }

    fun updateBrightness(brightness: Float) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(brightness = brightness) }
        }
    }

    fun setFocusMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(focusMode = enabled) }
            if (enabled) {
                _uiState.update { it.copy(uiBarsVisible = false) }
            }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateReaderPreferences { it.copy(keepScreenOn = enabled) }
        }
    }

    fun setContinuousRelatosPlayback(enabled: Boolean) {
        ttsPreferencesStore.setContinuousRelatosPlayback(enabled)
    }

    fun onLongPressListen() {
        if (_uiState.value.isContinuousListening) {
            ttsSessionManager.setShowFooterPlayer(true)
        } else {
            startListening(showFooter = true)
        }
    }

    fun hideFooterPlayer() {
        ttsSessionManager.setShowFooterPlayer(false)
    }

    fun startListening(showFooter: Boolean = _uiState.value.showFooterPlayer) {
        if (_uiState.value.isContinuousListening && !_uiState.value.isPaused) {
            if (showFooter) ttsSessionManager.setShowFooterPlayer(true)
            return
        }
        viewModelScope.launch {
            ttsSessionManager.startPlayback(
                buildTtsPlaybackRequest(
                    startSentenceIndex = 0,
                    showFooter = showFooter,
                    fromSentenceTap = false,
                ),
            )
        }
    }

    fun pauseListening() {
        if (!_uiState.value.isContinuousListening) return
        ttsSessionManager.pause()
    }

    fun resumeListening() {
        if (!_uiState.value.isContinuousListening) {
            startListening(showFooter = _uiState.value.showFooterPlayer)
            return
        }
        ttsSessionManager.resume()
    }

    fun stopListening() {
        ttsSessionManager.stop()
    }

    fun toggleTts() {
        if (_uiState.value.isContinuousListening) {
            stopListening()
        } else {
            startListening(showFooter = false)
        }
    }

    fun exportToAudio(title: String, format: AudioExportFormat, scope: AudioExportScope) {
        closeSheet()
        viewModelScope.launch {
            val rawText = when (scope) {
                AudioExportScope.CURRENT_PAGE -> extractCurrentPagePlainText()
                AudioExportScope.CURRENT_CHAPTER -> {
                    when (_uiState.value.format) {
                        BookFormat.EPUB -> epubEngine?.extractChaptersPlainText(listOf(currentChapterIndex)).orEmpty()
                        BookFormat.MARKDOWN -> extractMarkdownChaptersPlainText(listOf(currentChapterIndex))
                        else -> extractCurrentPagePlainText()
                    }
                }
                AudioExportScope.FULL_BOOK -> {
                    when (_uiState.value.format) {
                        BookFormat.EPUB -> {
                            val allIndices = epubMeta?.chapters?.indices?.toList().orEmpty()
                            epubEngine?.extractChaptersPlainText(allIndices).orEmpty()
                        }
                        BookFormat.MARKDOWN -> extractMarkdownChaptersPlainText(markdownChapters.indices.toList())
                        BookFormat.PDF -> pdfEngine?.extractAllText().orEmpty()
                        else -> ""
                    }
                }
            }
            if (rawText.isBlank()) {
                eventsChannel.send(ReaderEvent.ShowMessage("No se encontró texto para convertir a audio"))
                return@launch
            }
            audioExportCoordinator.enqueueExport(
                bookFileName = currentFileName,
                title = title,
                rawText = rawText,
                format = format,
            )
            eventsChannel.send(
                ReaderEvent.ShowMessage(
                    "Convirtiendo a ${format.extension.uppercase()} en segundo plano...",
                ),
            )
        }
    }

    fun cancelAudioExport() {
        audioExportCoordinator.cancelActiveExport()
    }

    private suspend fun extractCurrentPagePlainText(): String {
        return when (val c = _uiState.value.content) {
            is ReaderContentState.EpubReady -> ReaderPageSlicer.extractSlicePlainText(c.currentPage, separator = ". ")
            is ReaderContentState.PdfReady -> pdfEngine?.extractPageText(pdfPageIndex).orEmpty()
            else -> ""
        }
    }

    private fun extractMarkdownChaptersPlainText(chapterIndices: List<Int>): String =
        ReaderPageSlicer.extractChaptersPlainText(markdownChapters, chapterIndices)

    private fun computeRemainingWords(): Int {
        return when (_uiState.value.format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val currentChapterRemainingWords = epubChapterSlices
                    .drop(currentSubPageIndex)
                    .sumOf { slice ->
                        slice.blocks.sumOf { block ->
                            when (block) {
                                is EpubBlock.Heading -> TtsTextProcessor.countWords(block.text)
                                is EpubBlock.Paragraph -> TtsTextProcessor.countWords(block.text)
                                is EpubBlock.Quote -> TtsTextProcessor.countWords(block.text)
                                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> 0
                            }
                        }
                    }
                val subsequentChaptersWords = if (epubWordCountsPerChapter.isNotEmpty()) {
                    epubWordCountsPerChapter.drop(currentChapterIndex + 1).sum()
                } else {
                    val totalCh = (epubMeta?.chapters?.size ?: 1).coerceAtLeast(1)
                    val remainingCh = (totalCh - 1 - currentChapterIndex).coerceAtLeast(0)
                    val avgPerCh = currentChapterRemainingWords.coerceAtLeast(350)
                    remainingCh * avgPerCh
                }
                (currentChapterRemainingWords + subsequentChaptersWords).coerceAtLeast(0)
            }
            BookFormat.PDF -> {
                if (pdfWordCountsPerPage.isNotEmpty()) {
                    pdfWordCountsPerPage.drop(pdfPageIndex).sum()
                } else {
                    ((pdfPageCount - pdfPageIndex).coerceAtLeast(1)) * 240
                }
            }
            else -> 0
        }
    }

    private fun updateRemainingStatsInCoordinator() {
        val remainingWords = computeRemainingWords()
        val rate = ttsPreferencesStore.current.speechRate
        val remainingSeconds = TtsTextProcessor.estimateRemainingSeconds(remainingWords, rate)
        _uiState.update {
            it.copy(
                remainingBookWords = remainingWords,
                remainingBookSeconds = remainingSeconds,
            )
        }
        val activeTts = ttsSessionManager.sessionState.value
        if (activeTts.isActive && activeTts.fileName == currentFileName) {
            ttsPlaybackCoordinator.updateBookContext(
                chapterLabel = activeTts.currentLocationLabel.ifBlank { currentLocationLabel() },
                remainingWords = remainingWords,
                speechRate = rate,
            )
        }
    }

    private fun currentBookDisplayTitle(): String =
        (uiState.value.content as? ReaderContentState.EpubReady)?.bookTitle?.takeIf { it.isNotBlank() }
            ?: currentFileName.substringBeforeLast('.')

    private fun currentLocationLabel(): String {
        val pct = (_uiState.value.progressPercent * 100f).roundToInt().coerceIn(0, 100)
        return when (val c = _uiState.value.content) {
            is ReaderContentState.EpubReady ->
                "${c.currentPage.chapterTitle} (${c.currentPage.pageInChapter + 1}/${c.currentPage.totalPagesInChapter}) · $pct%"
            is ReaderContentState.PdfReady ->
                "Página ${c.currentPageIndex + 1}/${c.totalPages} · $pct%"
            else -> "$pct%"
        }
    }

    fun startSleepTimer(minutes: Int) {
        wasTimerActive = minutes > 0
        ttsPlaybackCoordinator.startSleepTimer(minutes)
        if (minutes > 0) {
            logReaderTimelineEvent(
                TimelineEventType.TIMER_ON,
                "Temporizador activado ($minutes min)",
            )
        }
    }

    fun cancelSleepTimer() {
        wasTimerActive = false
        ttsPlaybackCoordinator.cancelSleepTimer()
    }

    fun setScreenForeground(active: Boolean) {
        if (active) {
            if (readingActiveStartMs == 0L) {
                readingActiveStartMs = System.currentTimeMillis()
            }
        } else {
            flushReadingSession()
        }
    }

    private fun flushReadingSession() {
        val start = readingActiveStartMs
        if (start <= 0L) return
        readingActiveStartMs = 0L
        val elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        if (elapsedSec >= 3L) {
            val targetName = currentFileName
            viewModelScope.launch {
                libraryRepository.recordReadingSession(
                    fileName = targetName,
                    durationSeconds = elapsedSec,
                    source = ReadingSessionSource.READ,
                    startTimestamp = start,
                )
            }
        }
    }

    private fun logReaderTimelineEvent(type: TimelineEventType, detailLabel: String) {
        val targetName = currentFileName
        val (loc, page, posLabel) = when (_uiState.value.format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val locStr = "ch:$currentChapterIndex:pg:$currentSubPageIndex"
                val label = "Cap. ${currentChapterIndex + 1} · Pág. ${currentSubPageIndex + 1}"
                Triple(locStr, currentChapterIndex, label)
            }
            BookFormat.PDF -> {
                Triple(null, pdfPageIndex, "Pág. ${pdfPageIndex + 1}")
            }
            BookFormat.CBZ, BookFormat.CBR -> {
                Triple(null, comicPageIndex, "Pág. ${comicPageIndex + 1}")
            }
            BookFormat.UNKNOWN -> Triple(null, 0, "")
        }
        viewModelScope.launch {
            libraryRepository.recordTimelineEvent(
                fileName = targetName,
                eventType = type,
                detailLabel = detailLabel,
                positionLabel = posLabel,
                loc = loc,
                page = page,
            )
        }
    }

    fun jumpToTimelineTarget(loc: String?, page: Int) {
        closeSheet()
        viewModelScope.launch {
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> {
                    if (!loc.isNullOrBlank()) {
                        val (ch, pg) = ReaderPageSlicer.parseEpubLocation(loc)
                        loadEpubChapter(ch, pg)
                    } else {
                        loadEpubChapter(page, 0)
                    }
                }
                BookFormat.PDF -> {
                    pdfPageIndex = page.coerceIn(0, (pdfPageCount - 1).coerceAtLeast(0))
                    renderCurrentPdfPage()
                }
                BookFormat.CBZ, BookFormat.CBR -> {
                    comicPageIndex = page.coerceIn(0, (comicPageCount - 1).coerceAtLeast(0))
                    renderCurrentComicPage()
                }
                BookFormat.UNKNOWN -> Unit
            }
        }
    }

    fun jumpToTtsHistory(entry: TtsHistoryItem) {
        jumpToTimelineTarget(entry.loc, entry.page)
    }

    fun deleteTtsHistoryEntry(entry: TtsHistoryItem) {
        viewModelScope.launch {
            libraryRepository.deleteTtsHistoryEntry(entry.id)
        }
    }

    fun copyCurrentPageText() {
        viewModelScope.launch {
            val text = when (val c = _uiState.value.content) {
                is ReaderContentState.EpubReady -> {
                    c.currentPage.blocks.mapNotNull { block ->
                        when (block) {
                            is EpubBlock.Heading -> block.text
                            is EpubBlock.Paragraph -> block.text
                            is EpubBlock.Quote -> block.text
                            is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
                        }
                    }.joinToString("\n\n")
                }
                is ReaderContentState.PdfReady -> {
                    pdfEngine?.extractPageText(pdfPageIndex).orEmpty()
                }
                else -> {
                    eventsChannel.send(ReaderEvent.ShowMessage("Copiar disponible para EPUB y PDF"))
                    return@launch
                }
            }
            if (text.isBlank()) {
                eventsChannel.send(ReaderEvent.ShowMessage("No hay texto para copiar"))
            } else {
                eventsChannel.send(ReaderEvent.CopyToClipboard(text, "Texto copiado"))
            }
        }
    }

    fun copyChapters(chapterIndices: List<Int>) {
        if (chapterIndices.isEmpty()) {
            viewModelScope.launch {
                eventsChannel.send(ReaderEvent.ShowMessage("Ningún capítulo seleccionado"))
            }
            return
        }
        viewModelScope.launch {
            val text = if (_uiState.value.format == BookFormat.MARKDOWN) {
                extractMarkdownChaptersPlainText(chapterIndices)
            } else {
                val engine = epubEngine ?: return@launch
                engine.extractChaptersPlainText(chapterIndices)
            }
            closeSheet()
            eventsChannel.send(
                ReaderEvent.CopyToClipboard(
                    text = text,
                    confirmationMessage = "${chapterIndices.size} secciones copiadas",
                ),
            )
        }
    }

    fun selectTocEntry(entry: TocEntry) {
        closeSheet()
        viewModelScope.launch {
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> loadEpubChapter(entry.chapterIndex, 0)
                BookFormat.PDF -> {
                    pdfPageIndex = entry.chapterIndex.coerceIn(0, pdfPageCount - 1)
                    renderCurrentPdfPage()
                }
                else -> Unit
            }
        }
    }

    fun addBookmark() {
        val targetName = currentFileName
        viewModelScope.launch {
            val timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> {
                    val loc = "ch:$currentChapterIndex:pg:$currentSubPageIndex"
                    libraryRepository.addBookmark(
                        fileName = targetName,
                        name = "Cap. ${currentChapterIndex + 1} · $timeLabel",
                        loc = loc,
                        page = currentChapterIndex,
                    )
                }
                BookFormat.PDF -> {
                    libraryRepository.addBookmark(
                        fileName = targetName,
                        name = "Página ${pdfPageIndex + 1} · $timeLabel",
                        loc = null,
                        page = pdfPageIndex,
                    )
                }
                BookFormat.CBZ, BookFormat.CBR -> {
                    libraryRepository.addBookmark(
                        fileName = targetName,
                        name = "Página ${comicPageIndex + 1} · $timeLabel",
                        loc = null,
                        page = comicPageIndex,
                    )
                }
                BookFormat.UNKNOWN -> return@launch
            }
            eventsChannel.send(ReaderEvent.ShowMessage("Marcador guardado"))
        }
    }

    fun jumpToBookmark(bookmark: BookmarkItem) {
        closeSheet()
        viewModelScope.launch {
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> {
                    val (ch, pg) = ReaderPageSlicer.parseEpubLocation(bookmark.loc)
                    loadEpubChapter(ch, pg)
                }
                BookFormat.PDF -> {
                    pdfPageIndex = (bookmark.page ?: 0).coerceIn(0, pdfPageCount - 1)
                    renderCurrentPdfPage()
                }
                BookFormat.CBZ, BookFormat.CBR -> {
                    comicPageIndex = (bookmark.page ?: 0).coerceIn(0, comicPageCount - 1)
                    renderCurrentComicPage()
                }
                BookFormat.UNKNOWN -> Unit
            }
        }
    }

    fun deleteBookmark(bookmark: BookmarkItem) {
        val targetName = currentFileName
        viewModelScope.launch {
            libraryRepository.deleteBookmark(bookmark.id, targetName)
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun performSearch() {
        val q = _uiState.value.searchQuery.trim()
        if (q.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, searchResults = emptyList()) }
            val hits = when (_uiState.value.format) {
                BookFormat.EPUB -> epubEngine?.search(q).orEmpty()
                BookFormat.MARKDOWN -> searchMarkdownChapters(q)
                BookFormat.PDF -> pdfEngine?.search(q).orEmpty()
                else -> emptyList()
            }
            _uiState.update { it.copy(isSearching = false, searchResults = hits) }
        }
    }

    private fun searchMarkdownChapters(query: String): List<ReaderSearchHit> {
        val chapters = epubMeta?.chapters.orEmpty()
        return markdownChapters.mapIndexedNotNull { idx, blocks ->
            val joined = blocks.mapNotNull { block ->
                when (block) {
                    is EpubBlock.Heading -> block.text
                    is EpubBlock.Paragraph -> block.text
                    is EpubBlock.Quote -> block.text
                    is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
                }
            }.joinToString(" ")
            val excerpt = TextSearchUtils.findExcerpt(joined, query) ?: return@mapIndexedNotNull null
            ReaderSearchHit(
                title = chapters.getOrNull(idx)?.title ?: "Sección ${idx + 1}",
                excerpt = excerpt,
                chapterIndex = idx,
                pageNumber = 0,
            )
        }
    }

    fun selectSearchHit(chapterIndex: Int, pageNumber: Int) {
        closeSheet()
        viewModelScope.launch {
            when (_uiState.value.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> loadEpubChapter(chapterIndex, 0)
                BookFormat.PDF -> {
                    pdfPageIndex = pageNumber.coerceIn(0, pdfPageCount - 1)
                    renderCurrentPdfPage()
                }
                else -> Unit
            }
        }
    }

    private fun persistProgress(progress: Float, location: String?, page: Int) {
        val zoom = _uiState.value.preferences.fontSizePercent
        val targetName = currentFileName
        val relatoMode = isViewingRelato
        viewModelScope.launch {
            if (relatoMode || _uiState.value.format == BookFormat.MARKDOWN) {
                libraryRepository.updateRelatoProgress(
                    fileName = targetName,
                    progress = progress,
                    location = location,
                    page = page,
                )
            } else {
                libraryRepository.updateProgress(
                    fileName = targetName,
                    progress = progress,
                    location = location,
                    page = page,
                    zoomPercent = zoom,
                )
            }
        }
        if (!relatoMode && _uiState.value.format != BookFormat.MARKDOWN) {
            remoteSyncDebounceJob?.cancel()
            remoteSyncDebounceJob = viewModelScope.launch {
                delay(1_500)
                runCatching { libraryRepository.pushProgressToRemote() }
            }
        }
    }

    override fun onCleared() {
        flushReadingSession()
        remoteSyncDebounceJob?.cancel()
        pdfEngine?.close()
        currentPdfBitmap?.recycle()
        currentPdfBitmap = null
        // La sesión TTS activa continúa en TtsReaderSessionManager aunque el usuario salga del lector
        super.onCleared()
    }

    companion object {
        fun factory(
            fileName: String,
            remoteHref: String,
            isSaved: Boolean,
            container: AppContainer,
            isRelato: Boolean = false,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    fileName = fileName,
                    remoteHref = remoteHref,
                    isSaved = isSaved,
                    appContainer = container,
                    isRelato = isRelato,
                )
            }
        }
    }
}


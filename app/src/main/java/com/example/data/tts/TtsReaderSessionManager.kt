package com.example.data.tts

import android.content.Context
import com.example.data.local.SettingsRepository
import com.example.data.local.TtsPreferencesStore
import com.example.data.markdown.MarkdownParser
import com.example.data.model.BookFormat
import com.example.data.model.ReadingSessionSource
import com.example.data.model.TimelineEventType
import com.example.data.model.TtsActiveSessionState
import com.example.data.reader.EpubBlock
import com.example.data.reader.EpubBookMetadata
import com.example.data.reader.EpubEngine
import com.example.data.reader.PdfEngine
import com.example.data.reader.ReaderPageSlicer
import com.example.data.repository.LibraryRepository
import com.example.di.DispatcherProvider
import com.example.ui.reader.EpubPageContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class TtsPlaybackRequest(
    val fileName: String,
    val remoteHref: String,
    val isSaved: Boolean,
    val isRelato: Boolean,
    val format: BookFormat,
    val bookTitle: String,
    val localFile: File?,
    val epubMeta: EpubBookMetadata? = null,
    val markdownChapters: List<List<EpubBlock>> = emptyList(),
    val epubWordCountsPerChapter: List<Int> = emptyList(),
    val pdfPageCount: Int = 1,
    val pdfWordCountsPerPage: List<Int> = emptyList(),
    val startChapterIndex: Int = 0,
    val startSubPageIndex: Int = 0,
    val startPdfPageIndex: Int = 0,
    val startSentenceIndex: Int = 0,
    val fontScale: Float = 1.0f,
    val progressPercent: Float = 0f,
    val showFooter: Boolean = false,
    val fromSentenceTap: Boolean = false,
)

class TtsReaderSessionManager(
    context: Context,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val ttsPreferencesStore: TtsPreferencesStore,
    private val ttsController: ReaderTtsController,
    private val ttsPlaybackCoordinator: TtsPlaybackCoordinator,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)
    private val stateMutex = Mutex()

    private val _sessionState = MutableStateFlow(TtsActiveSessionState())
    val sessionState: StateFlow<TtsActiveSessionState> = _sessionState.asStateFlow()

    private val _messageEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messageEvents: SharedFlow<String> = _messageEvents.asSharedFlow()

    private var activeLocalFile: File? = null
    private var epubEngine: EpubEngine? = null
    private var pdfEngine: PdfEngine? = null
    private var epubMeta: EpubBookMetadata? = null
    private var markdownChapters: List<List<EpubBlock>> = emptyList()
    private var epubWordCountsPerChapter: List<Int> = emptyList()
    private var pdfWordCountsPerPage: List<Int> = emptyList()
    private var ttsChapterSlices: List<EpubPageContent> = emptyList()
    private var pdfPageCount: Int = 1

    private var ttsChapterIndex: Int = 0
    private var ttsSubPageIndex: Int = 0
    private var ttsPdfPageIndex: Int = 0
    private var currentFontScale: Float = 1.0f
    private var ttsSessionStartMs: Long = 0L
    private var wasTimerActive: Boolean = false

    init {
        ttsController.refreshEngines()

        ttsPreferencesStore.preferences
            .onEach { ttsPrefs ->
                ttsController.applyPreferences(ttsPrefs)
                if (_sessionState.value.isActive) {
                    updateCoordinatorContext()
                }
            }
            .launchIn(scope)

        settingsRepository.settingsFlow
            .onEach { settings ->
                val newScale = settings.readerPreferences.fontSizePercent / 100f
                if (newScale != currentFontScale) {
                    currentFontScale = newScale
                    val cur = _sessionState.value
                    if (cur.isActive && (cur.format == BookFormat.EPUB || cur.format == BookFormat.MARKDOWN)) {
                        scope.launch {
                            stateMutex.withLock {
                                if (_sessionState.value.isActive) {
                                    ttsChapterSlices = computeSlicesForChapter(ttsChapterIndex)?.second.orEmpty()
                                    ttsSubPageIndex = ttsSubPageIndex.coerceIn(0, (ttsChapterSlices.size - 1).coerceAtLeast(0))
                                    publishCursorToSession()
                                }
                            }
                        }
                    }
                }
            }
            .launchIn(scope)

        ttsController.isSpeaking
            .onEach { speaking ->
                _sessionState.update { state ->
                    if (!state.isActive) {
                        state.copy(isSpeaking = false)
                    } else {
                        state.copy(isSpeaking = speaking)
                    }
                }
            }
            .launchIn(scope)

        ttsController.currentSentenceIndex
            .onEach { sentIdx ->
                _sessionState.update { state ->
                    if (!state.isActive || sentIdx == null) {
                        state.copy(sentenceIndex = null)
                    } else {
                        state.copy(
                            chapterIndex = if (state.format == BookFormat.PDF) 0 else ttsChapterIndex,
                            subPageIndex = if (state.format == BookFormat.PDF) 0 else ttsSubPageIndex,
                            pdfPageIndex = if (state.format == BookFormat.PDF) ttsPdfPageIndex else 0,
                            sentenceIndex = sentIdx,
                        )
                    }
                }
            }
            .launchIn(scope)

        ttsController.pageUtteranceCompleted
            .onEach {
                val cur = _sessionState.value
                if (cur.isActive && !cur.isPaused) {
                    scope.launch {
                        stateMutex.withLock {
                            val latest = _sessionState.value
                            if (latest.isActive && !latest.isPaused) {
                                advancePageAndContinueInternal()
                            }
                        }
                    }
                }
            }
            .launchIn(scope)

        ttsPlaybackCoordinator.state
            .onEach { globalState ->
                if (wasTimerActive && !globalState.timerActive && globalState.timerRemainingSeconds == 0) {
                    wasTimerActive = false
                    if (_sessionState.value.isActive) {
                        logTimelineEvent(TimelineEventType.TIMER_ENDED, "Temporizador finalizado")
                    }
                } else if (globalState.timerActive) {
                    wasTimerActive = true
                }
                _sessionState.update { cur ->
                    if (!cur.isActive) cur
                    else cur.copy(showFooterPlayer = globalState.showFooterPlayer)
                }
            }
            .launchIn(scope)

        ttsPlaybackCoordinator.commands
            .onEach { command ->
                when (command) {
                    TtsRemoteCommand.TogglePlayPause -> {
                        val cur = _sessionState.value
                        if (cur.isActive && !cur.isPaused) {
                            pause()
                        } else if (cur.isActive && cur.isPaused) {
                            resume()
                        }
                    }
                    TtsRemoteCommand.Pause -> pause()
                    TtsRemoteCommand.Resume -> resume()
                    TtsRemoteCommand.NextSentence -> nextSentence()
                    TtsRemoteCommand.PrevSentence -> prevSentence()
                    TtsRemoteCommand.NextPage -> {
                        if (_sessionState.value.isActive) {
                            scope.launch {
                                stateMutex.withLock {
                                    if (_sessionState.value.isActive) {
                                        advancePageAndContinueInternal()
                                    }
                                }
                            }
                        }
                    }
                    TtsRemoteCommand.PrevPage -> {
                        if (_sessionState.value.isActive) {
                            scope.launch {
                                stateMutex.withLock {
                                    if (_sessionState.value.isActive) {
                                        retreatPageAndContinueInternal()
                                    }
                                }
                            }
                        }
                    }
                    TtsRemoteCommand.Stop -> stop()
                }
            }
            .launchIn(scope)
    }

    suspend fun startPlayback(request: TtsPlaybackRequest): Boolean = stateMutex.withLock {
        if (request.format != BookFormat.EPUB &&
            request.format != BookFormat.MARKDOWN &&
            request.format != BookFormat.PDF
        ) {
            _messageEvents.tryEmit("Lectura en voz disponible para EPUB, PDF y Relatos")
            return@withLock false
        }

        val currentSession = _sessionState.value
        val isSwitchingBook = currentSession.isActive && currentSession.fileName != request.fileName
        if (isSwitchingBook) {
            flushTtsSessionInternal()
            ttsController.stop()
            releaseEngines()
        }

        currentFontScale = request.fontScale.coerceIn(0.6f, 2.0f)

        val needInitDocument = !currentSession.isActive ||
            isSwitchingBook ||
            activeLocalFile?.absolutePath != request.localFile?.absolutePath ||
            (request.format == BookFormat.MARKDOWN && markdownChapters.isEmpty()) ||
            (request.format == BookFormat.EPUB && epubMeta == null) ||
            (request.format == BookFormat.PDF && pdfEngine == null)

        if (needInitDocument) {
            releaseEngines()
            activeLocalFile = request.localFile
            when (request.format) {
                BookFormat.EPUB -> {
                    val file = request.localFile
                    val engine = if (file != null && file.exists()) EpubEngine(file, dispatchers) else null
                    epubEngine = engine
                    epubMeta = request.epubMeta ?: engine?.loadMetadata()
                    epubWordCountsPerChapter = request.epubWordCountsPerChapter.ifEmpty {
                        runCatching { engine?.getWordCountsPerChapter().orEmpty() }.getOrDefault(emptyList())
                    }
                    markdownChapters = emptyList()
                }
                BookFormat.MARKDOWN -> {
                    epubMeta = request.epubMeta
                    markdownChapters = request.markdownChapters
                    epubWordCountsPerChapter = request.epubWordCountsPerChapter
                    if ((epubMeta == null || markdownChapters.isEmpty()) && request.localFile?.exists() == true) {
                        val parsed = withContext(dispatchers.io) {
                            MarkdownParser.parseForReader(
                                request.localFile.readText(Charsets.UTF_8),
                                request.fileName.substringBeforeLast('.'),
                            )
                        }
                        epubMeta = parsed.metadata
                        markdownChapters = parsed.chaptersBlocks
                        epubWordCountsPerChapter = parsed.wordCountsPerChapter
                    }
                }
                BookFormat.PDF -> {
                    val file = request.localFile
                    if (file == null || !file.exists()) {
                        _messageEvents.tryEmit("No se encontró el archivo PDF para lectura por voz")
                        return@withLock false
                    }
                    val engine = PdfEngine(appContext, file, dispatchers)
                    pdfEngine = engine
                    pdfPageCount = engine.getPageCount().coerceAtLeast(request.pdfPageCount.coerceAtLeast(1))
                    pdfWordCountsPerPage = request.pdfWordCountsPerPage
                    if (pdfWordCountsPerPage.isEmpty()) {
                        scope.launch {
                            val counts = runCatching { engine.getWordCountsPerPage() }.getOrDefault(emptyList())
                            if (_sessionState.value.fileName == request.fileName) {
                                pdfWordCountsPerPage = counts
                                updateCoordinatorContext()
                            }
                        }
                    }
                }
                else -> return@withLock false
            }
        } else {
            if (request.epubWordCountsPerChapter.isNotEmpty() && epubWordCountsPerChapter.isEmpty()) {
                epubWordCountsPerChapter = request.epubWordCountsPerChapter
            }
            if (request.pdfWordCountsPerPage.isNotEmpty() && pdfWordCountsPerPage.isEmpty()) {
                pdfWordCountsPerPage = request.pdfWordCountsPerPage
            }
        }

        ttsChapterIndex = request.startChapterIndex
        ttsPdfPageIndex = request.startPdfPageIndex.coerceIn(0, (pdfPageCount - 1).coerceAtLeast(0))
        if (request.format == BookFormat.EPUB || request.format == BookFormat.MARKDOWN) {
            val computed = computeSlicesForChapter(ttsChapterIndex)
            if (computed == null || computed.second.isEmpty()) {
                _messageEvents.tryEmit("No hay texto legible en esta página")
                return@withLock false
            }
            ttsChapterIndex = computed.first
            ttsChapterSlices = computed.second
            ttsSubPageIndex = request.startSubPageIndex.coerceIn(0, ttsChapterSlices.lastIndex)
        } else {
            ttsChapterSlices = emptyList()
            ttsSubPageIndex = 0
        }

        val sentences = extractCurrentCursorSentences()
        if (sentences.isEmpty()) {
            _messageEvents.tryEmit("No hay texto legible en esta página")
            return@withLock false
        }

        val safeSentenceIdx = request.startSentenceIndex.coerceIn(0, sentences.lastIndex)
        val pct = (computeProgressFraction().takeIf { it > 0f } ?: request.progressPercent)
            .let { (it * 100f).roundToInt().coerceIn(0, 100) }

        val shouldRecordStart = !currentSession.isActive ||
            isSwitchingBook ||
            !request.fromSentenceTap ||
            currentSession.isPaused

        if (shouldRecordStart) {
            when (request.format) {
                BookFormat.EPUB, BookFormat.MARKDOWN -> {
                    val loc = "ch:$ttsChapterIndex:pg:$ttsSubPageIndex"
                    val label = if (request.isRelato) {
                        "Sección ${ttsChapterIndex + 1} · Pág. ${ttsSubPageIndex + 1} · $pct%"
                    } else {
                        "Cap. ${ttsChapterIndex + 1} · Pág. ${ttsSubPageIndex + 1} · $pct%"
                    }
                    libraryRepository.recordTtsStart(
                        fileName = request.fileName,
                        positionLabel = label,
                        excerpt = sentences[safeSentenceIdx].take(100),
                        loc = loc,
                        page = ttsChapterIndex,
                    )
                }
                BookFormat.PDF -> {
                    libraryRepository.recordTtsStart(
                        fileName = request.fileName,
                        positionLabel = "Página ${ttsPdfPageIndex + 1} · $pct%",
                        excerpt = sentences[safeSentenceIdx].take(100),
                        loc = null,
                        page = ttsPdfPageIndex,
                    )
                }
                else -> Unit
            }
        }

        val locLabel = formatCursorLocationLabel(request.format)
        _sessionState.value = TtsActiveSessionState(
            isActive = true,
            isPlaying = true,
            isPaused = false,
            isSpeaking = true,
            fileName = request.fileName,
            remoteHref = request.remoteHref,
            isSaved = request.isSaved,
            isRelato = request.isRelato,
            format = request.format,
            bookTitle = request.bookTitle.ifBlank { request.fileName.substringBeforeLast('.') },
            chapterIndex = if (request.format == BookFormat.PDF) 0 else ttsChapterIndex,
            subPageIndex = if (request.format == BookFormat.PDF) 0 else ttsSubPageIndex,
            pdfPageIndex = if (request.format == BookFormat.PDF) ttsPdfPageIndex else 0,
            sentenceIndex = safeSentenceIdx,
            showFooterPlayer = request.showFooter,
            currentLocationLabel = locLabel,
        )

        val remainingWords = computeRemainingWords()
        ttsPlaybackCoordinator.onBookPlaybackStarted(
            bookFileName = request.fileName,
            bookTitle = _sessionState.value.bookTitle,
            chapterLabel = locLabel,
            remainingWords = remainingWords,
            speechRate = ttsPreferencesStore.current.speechRate,
            showFooterPlayer = request.showFooter,
        )
        ttsSessionStartMs = System.currentTimeMillis()
        logTimelineEvent(
            TimelineEventType.PLAYED,
            if (request.fromSentenceTap) "Reproducido · Desde frase" else "Reproducido · Lectura en voz",
        )
        ttsController.speakSentences(
            sentences = sentences,
            startIndex = safeSentenceIdx,
            preferredEnginePackage = ttsPreferencesStore.current.enginePackage,
        )
        return@withLock true
    }

    fun updateRemainingContextFromReader(
        epubWordCounts: List<Int> = emptyList(),
        pdfWordCounts: List<Int> = emptyList(),
    ) {
        if (epubWordCounts.isNotEmpty()) epubWordCountsPerChapter = epubWordCounts
        if (pdfWordCounts.isNotEmpty()) pdfWordCountsPerPage = pdfWordCounts
        if (_sessionState.value.isActive) {
            updateCoordinatorContext()
        }
    }

    fun setShowFooterPlayer(show: Boolean) {
        ttsPlaybackCoordinator.setShowFooterPlayer(show)
        _sessionState.update { state ->
            if (!state.isActive) state else state.copy(showFooterPlayer = show)
        }
    }

    fun pause() {
        val cur = _sessionState.value
        if (!cur.isActive || cur.isPaused) return
        ttsController.pause()
        flushTtsSessionInternal()
        _sessionState.update { it.copy(isPlaying = false, isPaused = true, isSpeaking = false) }
        ttsPlaybackCoordinator.onPlaybackPaused()
        logTimelineEvent(TimelineEventType.PAUSED, "Pausado · Lectura en voz")
    }

    fun resume() {
        val cur = _sessionState.value
        if (!cur.isActive) return
        val resumed = ttsController.resume()
        ttsSessionStartMs = System.currentTimeMillis()
        _sessionState.update { it.copy(isPlaying = true, isPaused = false) }
        ttsPlaybackCoordinator.onPlaybackResumed()
        logTimelineEvent(TimelineEventType.PLAYED, "Reanudado · Lectura en voz")
        if (!resumed) {
            scope.launch {
                stateMutex.withLock {
                    if (_sessionState.value.isActive && !_sessionState.value.isPaused) {
                        speakTtsCursorPageInternal(startAtLastSentence = false)
                    }
                }
            }
        }
    }

    fun stop() {
        val wasActive = _sessionState.value.isActive
        if (wasActive) {
            flushTtsSessionInternal()
            logTimelineEvent(TimelineEventType.PAUSED, "Detenido · Lectura en voz")
        }
        ttsController.stop()
        ttsPlaybackCoordinator.onPlaybackStopped()
        releaseEngines()
        activeLocalFile = null
        epubMeta = null
        markdownChapters = emptyList()
        epubWordCountsPerChapter = emptyList()
        pdfWordCountsPerPage = emptyList()
        ttsChapterSlices = emptyList()
        ttsChapterIndex = 0
        ttsSubPageIndex = 0
        ttsPdfPageIndex = 0
        _sessionState.value = TtsActiveSessionState()
    }

    fun nextSentence() {
        if (!_sessionState.value.isActive) return
        if (ttsController.stepSentence(+1)) {
            _sessionState.update { it.copy(isPlaying = true, isPaused = false) }
            ttsPlaybackCoordinator.onPlaybackResumed()
        } else {
            scope.launch {
                stateMutex.withLock {
                    if (_sessionState.value.isActive) {
                        _sessionState.update { it.copy(isPlaying = true, isPaused = false) }
                        ttsPlaybackCoordinator.onPlaybackResumed()
                        advancePageAndContinueInternal()
                    }
                }
            }
        }
    }

    fun prevSentence() {
        if (!_sessionState.value.isActive) return
        if (ttsController.stepSentence(-1)) {
            _sessionState.update { it.copy(isPlaying = true, isPaused = false) }
            ttsPlaybackCoordinator.onPlaybackResumed()
        } else {
            scope.launch {
                stateMutex.withLock {
                    if (_sessionState.value.isActive) {
                        _sessionState.update { it.copy(isPlaying = true, isPaused = false) }
                        ttsPlaybackCoordinator.onPlaybackResumed()
                        retreatPageAndContinueInternal()
                    }
                }
            }
        }
    }

    private suspend fun advancePageAndContinueInternal() {
        val cur = _sessionState.value
        if (!cur.isActive || cur.isPaused) return

        val moved = moveTtsCursorNextPage(cur.format)
        if (moved) {
            publishCursorToSession()
            persistBackgroundProgress()
            speakTtsCursorPageInternal(startAtLastSentence = false)
            return
        }

        // Fin del documento actual: revisar reproducción continua en Relatos
        if (cur.isRelato && ttsPreferencesStore.current.continuousRelatosPlayback) {
            val allowHidden = settingsRepository.vaultUnlockedFlow.value
            val nextRelato = libraryRepository.getNextRelatoForContinuousPlayback(
                currentFileName = cur.fileName,
                includeHidden = allowHidden,
            )
            if (nextRelato != null) {
                val fileRes = libraryRepository.ensureLocalRelatoFile(
                    fileName = nextRelato.fileName,
                    remoteHref = nextRelato.remoteHref,
                )
                val nextFile = fileRes.getOrNull()
                if (nextFile != null && nextFile.exists()) {
                    val parsed = withContext(dispatchers.io) {
                        MarkdownParser.parseForReader(
                            nextFile.readText(Charsets.UTF_8),
                            nextRelato.fileName.substringBeforeLast('.'),
                        )
                    }
                    flushTtsSessionInternal()
                    activeLocalFile = nextFile
                    epubMeta = parsed.metadata
                    markdownChapters = parsed.chaptersBlocks
                    epubWordCountsPerChapter = parsed.wordCountsPerChapter
                    ttsChapterIndex = 0
                    ttsSubPageIndex = 0
                    ttsPdfPageIndex = 0
                    ttsChapterSlices = computeSlicesForChapter(0)?.second.orEmpty()

                    val firstSentences = extractCurrentCursorSentences()
                    if (firstSentences.isNotEmpty()) {
                        val bookTitle = parsed.metadata.title.ifBlank { nextRelato.title }
                        val locLabel = formatCursorLocationLabel(BookFormat.MARKDOWN)
                        libraryRepository.recordTtsStart(
                            fileName = nextRelato.fileName,
                            positionLabel = "Sección 1 · Pág. 1 · 0%",
                            excerpt = firstSentences.first().take(100),
                            loc = "ch:0:pg:0",
                            page = 0,
                        )
                        _sessionState.value = TtsActiveSessionState(
                            isActive = true,
                            isPlaying = true,
                            isPaused = false,
                            isSpeaking = true,
                            fileName = nextRelato.fileName,
                            remoteHref = nextRelato.remoteHref,
                            isSaved = false,
                            isRelato = true,
                            format = BookFormat.MARKDOWN,
                            bookTitle = bookTitle,
                            chapterIndex = 0,
                            subPageIndex = 0,
                            pdfPageIndex = 0,
                            sentenceIndex = 0,
                            showFooterPlayer = cur.showFooterPlayer,
                            currentLocationLabel = locLabel,
                        )
                        ttsPlaybackCoordinator.onBookPlaybackStarted(
                            bookFileName = nextRelato.fileName,
                            bookTitle = bookTitle,
                            chapterLabel = locLabel,
                            remainingWords = computeRemainingWords(),
                            speechRate = ttsPreferencesStore.current.speechRate,
                            showFooterPlayer = cur.showFooterPlayer,
                        )
                        ttsSessionStartMs = System.currentTimeMillis()
                        _messageEvents.tryEmit("Siguiente relato: ${nextRelato.title}")
                        speakTtsCursorPageInternal(startAtLastSentence = false)
                        return
                    }
                }
            }
        }

        val endMsg = if (cur.isRelato) "Fin del relato alcanzado" else "Fin del libro alcanzado"
        stop()
        _messageEvents.tryEmit(endMsg)
    }

    private suspend fun retreatPageAndContinueInternal() {
        val cur = _sessionState.value
        if (!cur.isActive || cur.isPaused) return
        val moved = moveTtsCursorPrevPage(cur.format)
        if (moved) {
            publishCursorToSession()
            persistBackgroundProgress()
            speakTtsCursorPageInternal(startAtLastSentence = true)
        } else {
            speakTtsCursorPageInternal(startAtLastSentence = false)
        }
    }

    private suspend fun speakTtsCursorPageInternal(startAtLastSentence: Boolean) {
        val cur = _sessionState.value
        val sentences = extractCurrentCursorSentences()
        if (sentences.isEmpty()) {
            if (cur.isActive && !cur.isPaused) {
                if (startAtLastSentence) {
                    retreatPageAndContinueInternal()
                } else {
                    advancePageAndContinueInternal()
                }
            }
            return
        }

        val startIdx = if (startAtLastSentence) sentences.lastIndex else 0
        updateCoordinatorContext()
        ttsController.speakSentences(
            sentences = sentences,
            startIndex = startIdx,
            preferredEnginePackage = ttsPreferencesStore.current.enginePackage,
        )
    }

    private suspend fun extractCurrentCursorSentences(): List<String> {
        return when (_sessionState.value.format.takeIf { it != BookFormat.UNKNOWN } ?: inferActiveFormat()) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                if (ttsChapterSlices.isEmpty()) {
                    ttsChapterSlices = computeSlicesForChapter(ttsChapterIndex)?.second.orEmpty()
                }
                val slice = ttsChapterSlices.getOrNull(ttsSubPageIndex)
                if (slice != null) ReaderPageSlicer.extractSentencesForSlice(slice) else emptyList()
            }
            BookFormat.PDF -> {
                val txt = pdfEngine?.extractPageText(ttsPdfPageIndex).orEmpty()
                TtsTextProcessor.splitIntoSentences(txt)
            }
            else -> emptyList()
        }
    }

    private fun inferActiveFormat(): BookFormat = when {
        pdfEngine != null -> BookFormat.PDF
        markdownChapters.isNotEmpty() -> BookFormat.MARKDOWN
        epubMeta != null -> BookFormat.EPUB
        else -> BookFormat.UNKNOWN
    }

    private suspend fun computeSlicesForChapter(chapterIdx: Int): Pair<Int, List<EpubPageContent>>? {
        val meta = epubMeta ?: return null
        if (meta.chapters.isEmpty()) return null
        val safeCh = chapterIdx.coerceIn(0, meta.chapters.lastIndex)
        val blocks = if (markdownChapters.isNotEmpty()) {
            markdownChapters.getOrNull(safeCh).orEmpty()
        } else {
            epubEngine?.loadChapterBlocks(safeCh) ?: return null
        }
        val slices = withContext(dispatchers.default) {
            ReaderPageSlicer.sliceChapterIntoPages(
                chapterIndex = safeCh,
                chapterTitle = meta.chapters[safeCh].title,
                blocks = blocks,
                fontScale = currentFontScale,
            )
        }
        return safeCh to slices
    }

    private suspend fun moveTtsCursorNextPage(format: BookFormat): Boolean {
        return when (format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val totalChapters = epubMeta?.chapters?.size ?: 0
                if (ttsChapterSlices.isEmpty()) {
                    ttsChapterSlices = computeSlicesForChapter(ttsChapterIndex)?.second.orEmpty()
                }
                if (ttsSubPageIndex < ttsChapterSlices.lastIndex) {
                    ttsSubPageIndex++
                    true
                } else if (ttsChapterIndex < totalChapters - 1) {
                    ttsChapterIndex++
                    ttsSubPageIndex = 0
                    ttsChapterSlices = computeSlicesForChapter(ttsChapterIndex)?.second.orEmpty()
                    true
                } else {
                    false
                }
            }
            BookFormat.PDF -> {
                if (ttsPdfPageIndex < pdfPageCount - 1) {
                    ttsPdfPageIndex++
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    private suspend fun moveTtsCursorPrevPage(format: BookFormat): Boolean {
        return when (format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                if (ttsSubPageIndex > 0) {
                    ttsSubPageIndex--
                    true
                } else if (ttsChapterIndex > 0) {
                    ttsChapterIndex--
                    ttsChapterSlices = computeSlicesForChapter(ttsChapterIndex)?.second.orEmpty()
                    ttsSubPageIndex = ttsChapterSlices.lastIndex.coerceAtLeast(0)
                    true
                } else {
                    false
                }
            }
            BookFormat.PDF -> {
                if (ttsPdfPageIndex > 0) {
                    ttsPdfPageIndex--
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    private fun publishCursorToSession() {
        val cur = _sessionState.value
        val label = formatCursorLocationLabel(cur.format)
        _sessionState.update {
            it.copy(
                chapterIndex = if (cur.format == BookFormat.PDF) 0 else ttsChapterIndex,
                subPageIndex = if (cur.format == BookFormat.PDF) 0 else ttsSubPageIndex,
                pdfPageIndex = if (cur.format == BookFormat.PDF) ttsPdfPageIndex else 0,
                currentLocationLabel = label,
            )
        }
    }

    private fun updateCoordinatorContext() {
        val cur = _sessionState.value
        if (!cur.isActive) return
        val label = formatCursorLocationLabel(cur.format)
        _sessionState.update { it.copy(currentLocationLabel = label) }
        ttsPlaybackCoordinator.updateBookContext(
            chapterLabel = label,
            remainingWords = computeRemainingWords(),
            speechRate = ttsPreferencesStore.current.speechRate,
        )
    }

    private fun formatCursorLocationLabel(format: BookFormat): String {
        val pct = (computeProgressFraction() * 100f).roundToInt().coerceIn(0, 100)
        return when (format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val chTitle = epubMeta?.chapters?.getOrNull(ttsChapterIndex)?.title
                    ?: "Sección ${ttsChapterIndex + 1}"
                val totalPg = ttsChapterSlices.size.coerceAtLeast(1)
                "$chTitle (${ttsSubPageIndex + 1}/$totalPg) · $pct%"
            }
            BookFormat.PDF -> "Página ${ttsPdfPageIndex + 1}/$pdfPageCount · $pct%"
            else -> "$pct%"
        }
    }

    private fun computeProgressFraction(): Float {
        val fmt = _sessionState.value.format.takeIf { it != BookFormat.UNKNOWN } ?: inferActiveFormat()
        return when (fmt) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val totalChapters = (epubMeta?.chapters?.size ?: 1).coerceAtLeast(1)
                val pagesInCh = ttsChapterSlices.size.coerceAtLeast(1)
                val chFraction = (ttsSubPageIndex + 1).toFloat() / pagesInCh.toFloat()
                ((ttsChapterIndex + chFraction) / totalChapters.toFloat()).coerceIn(0f, 1f)
            }
            BookFormat.PDF -> ((ttsPdfPageIndex + 1).toFloat() / pdfPageCount.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    private fun computeRemainingWords(): Int {
        val fmt = _sessionState.value.format.takeIf { it != BookFormat.UNKNOWN } ?: inferActiveFormat()
        return when (fmt) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> {
                val currentChapterRemaining = ttsChapterSlices
                    .drop(ttsSubPageIndex)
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
                val subsequentChapters = if (epubWordCountsPerChapter.isNotEmpty()) {
                    epubWordCountsPerChapter.drop(ttsChapterIndex + 1).sum()
                } else {
                    val totalCh = (epubMeta?.chapters?.size ?: 1).coerceAtLeast(1)
                    val remainingCh = (totalCh - 1 - ttsChapterIndex).coerceAtLeast(0)
                    val avg = currentChapterRemaining.coerceAtLeast(350)
                    remainingCh * avg
                }
                (currentChapterRemaining + subsequentChapters).coerceAtLeast(0)
            }
            BookFormat.PDF -> {
                if (pdfWordCountsPerPage.isNotEmpty()) {
                    pdfWordCountsPerPage.drop(ttsPdfPageIndex).sum()
                } else {
                    ((pdfPageCount - ttsPdfPageIndex).coerceAtLeast(1)) * 240
                }
            }
            else -> 0
        }
    }

    private fun persistBackgroundProgress() {
        val cur = _sessionState.value
        if (!cur.isActive || cur.fileName.isBlank()) return
        val progress = computeProgressFraction()
        val zoom = (currentFontScale * 100f).roundToInt().coerceIn(60, 200)
        scope.launch {
            if (cur.isRelato || cur.format == BookFormat.MARKDOWN) {
                libraryRepository.updateRelatoProgress(
                    fileName = cur.fileName,
                    progress = progress,
                    location = "ch:$ttsChapterIndex:pg:$ttsSubPageIndex",
                    page = ttsChapterIndex,
                )
            } else if (cur.format == BookFormat.PDF) {
                libraryRepository.updateProgress(
                    fileName = cur.fileName,
                    progress = progress,
                    location = null,
                    page = ttsPdfPageIndex,
                    zoomPercent = zoom,
                )
            } else {
                libraryRepository.updateProgress(
                    fileName = cur.fileName,
                    progress = progress,
                    location = "ch:$ttsChapterIndex:pg:$ttsSubPageIndex",
                    page = ttsChapterIndex,
                    zoomPercent = zoom,
                )
            }
        }
    }

    private fun flushTtsSessionInternal() {
        val start = ttsSessionStartMs
        if (start <= 0L) return
        ttsSessionStartMs = 0L
        val elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        val targetName = _sessionState.value.fileName
        if (elapsedSec >= 3L && targetName.isNotBlank()) {
            scope.launch {
                libraryRepository.recordReadingSession(
                    fileName = targetName,
                    durationSeconds = elapsedSec,
                    source = ReadingSessionSource.TTS,
                    startTimestamp = start,
                )
            }
        }
    }

    private fun logTimelineEvent(type: TimelineEventType, detailLabel: String) {
        val cur = _sessionState.value
        if (cur.fileName.isBlank()) return
        val (loc, page, posLabel) = when (cur.format) {
            BookFormat.EPUB, BookFormat.MARKDOWN -> Triple(
                "ch:$ttsChapterIndex:pg:$ttsSubPageIndex",
                ttsChapterIndex,
                "Cap. ${ttsChapterIndex + 1} · Pág. ${ttsSubPageIndex + 1}",
            )
            BookFormat.PDF -> Triple(null, ttsPdfPageIndex, "Pág. ${ttsPdfPageIndex + 1}")
            else -> Triple(null, 0, "")
        }
        scope.launch {
            libraryRepository.recordTimelineEvent(
                fileName = cur.fileName,
                eventType = type,
                detailLabel = detailLabel,
                positionLabel = posLabel,
                loc = loc,
                page = page,
            )
        }
    }

    private fun releaseEngines() {
        runCatching { pdfEngine?.close() }
        pdfEngine = null
        epubEngine = null
    }
}

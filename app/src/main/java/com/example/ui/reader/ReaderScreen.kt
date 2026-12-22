package com.example.ui.reader

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.BookFormat
import com.example.data.model.ReaderPreferences
import com.example.data.model.ReaderTextAlign
import com.example.data.reader.EpubBlock
import com.example.data.tts.TtsTextProcessor
import com.example.ui.audio.AudioExportScope
import com.example.ui.audio.ExportAudioDialog
import com.example.ui.components.FullScreenCircularTimerOverlay
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onOpenTimeline: (bookFileName: String, initialTab: Int) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val view = LocalView.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setScreenForeground(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setScreenForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setScreenForeground(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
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

    // Controlar pantalla siempre activa y barras inmersivas según estado Focus/UI
    DisposableEffect(uiState.preferences.keepScreenOn, uiState.uiBarsVisible, uiState.preferences.focusMode) {
        val window = (context as? Activity)?.window
        if (window != null) {
            if (uiState.preferences.keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (!uiState.uiBarsVisible || uiState.preferences.focusMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val window = (context as? Activity)?.window
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ReaderEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is ReaderEvent.CopyToClipboard -> {
                    clipboard.setText(AnnotatedString(event.text))
                    snackbarHostState.showSnackbar(event.confirmationMessage)
                }
            }
        }
    }

    val paper = uiState.preferences.paperTheme
    val dimAlpha = (1f - uiState.preferences.brightness).coerceIn(0f, 0.72f)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = paper.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(paper.background),
        ) {
            // Lienzo principal según formato (EPUB / PDF / CBZ-CBR)
            when (val content = uiState.content) {
                is ReaderContentState.Loading -> {
                    CircularProgressIndicator(
                        color = paper.accent,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                is ReaderContentState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = content.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = paper.text,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                is ReaderContentState.EpubReady -> {
                    EpubReaderViewport(
                        content = content,
                        preferences = uiState.preferences,
                        highlightedChapterIndex = uiState.highlightedChapterIndex,
                        highlightedPageIndex = uiState.highlightedPageIndex,
                        highlightedSentenceIndex = uiState.highlightedSentenceIndex,
                        isTtsActive = uiState.isContinuousListening,
                        onSentenceTap = viewModel::speakFromSentenceInCurrentPage,
                        onPrevPage = viewModel::prevPage,
                        onNextPage = viewModel::nextPage,
                        onToggleBars = viewModel::toggleBarsVisible,
                    )
                }

                is ReaderContentState.PdfReady -> {
                    PdfReaderViewport(
                        content = content,
                        onPrevPage = viewModel::prevPage,
                        onNextPage = viewModel::nextPage,
                        onToggleBars = viewModel::toggleBarsVisible,
                    )
                }

                is ReaderContentState.ComicReady -> {
                    ComicReaderViewport(
                        content = content,
                        onPrevPage = viewModel::prevPage,
                        onNextPage = viewModel::nextPage,
                        onToggleBars = viewModel::toggleBarsVisible,
                    )
                }
            }

            // Capa sutil de ajuste de brillo
            if (dimAlpha > 0.02f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha)),
                )
            }

            // Barra superior inmersiva + banner de exportación en curso
            AnimatedVisibility(
                visible = uiState.uiBarsVisible,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ReaderTopBar(
                        title = uiState.fileName.substringBeforeLast('.'),
                        format = uiState.format,
                        paperBackground = paper.background,
                        paperText = paper.text,
                        onBack = onNavigateBack,
                        onSearchClick = { viewModel.openSheet(ReaderSheetType.SEARCH) },
                        onBookmarksClick = { viewModel.openSheet(ReaderSheetType.BOOKMARKS) },
                        onTocClick = { viewModel.openSheet(ReaderSheetType.TOC) },
                        onCopyClick = viewModel::copyCurrentPageText,
                        onMultiCopyClick = { viewModel.openSheet(ReaderSheetType.MULTI_COPY) },
                        onExportAudioClick = { viewModel.openSheet(ReaderSheetType.EXPORT_AUDIO) },
                    )
                    if (uiState.audioExportState.isExporting) {
                        val exportState = uiState.audioExportState
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Convirtiendo audio (${exportState.currentChunk}/${exportState.totalChunks})...",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = viewModel::cancelAudioExport) {
                                        Text("Cancelar")
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { exportState.progressFraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // Barra inferior flotante tipo píldora iOS (si no está desplegado el player completo)
            AnimatedVisibility(
                visible = uiState.uiBarsVisible && !uiState.showFooterPlayer,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
            ) {
                ReaderFloatingPillBar(
                    format = uiState.format,
                    progressPercent = uiState.progressPercent,
                    isListening = uiState.isContinuousListening,
                    timerActive = uiState.timerActive,
                    timerRemainingSeconds = uiState.timerRemainingSeconds,
                    onOpenTimer = { viewModel.openSheet(ReaderSheetType.TIMER) },
                    onToggleTts = {
                        ensureNotificationPermission()
                        viewModel.toggleTts()
                    },
                    onLongPressListen = {
                        ensureNotificationPermission()
                        viewModel.onLongPressListen()
                    },
                    onOpenAppearance = { viewModel.openSheet(ReaderSheetType.APPEARANCE) },
                    onToggleAaPopover = viewModel::toggleAaPopover,
                    onRotateComic = viewModel::rotateComic90,
                    onFullscreenToggle = viewModel::toggleBarsVisible,
                )
            }

            // Reproductor de audio a pie de página al mantener pulsado "Escuchar"
            AnimatedVisibility(
                visible = uiState.showFooterPlayer &&
                    (uiState.format == BookFormat.EPUB || uiState.format == BookFormat.PDF || uiState.format == BookFormat.MARKDOWN),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp, start = 14.dp, end = 14.dp),
            ) {
                val subtitleLabel = when (val c = uiState.content) {
                    is ReaderContentState.EpubReady -> c.currentPage.chapterTitle
                    is ReaderContentState.PdfReady -> "Página ${c.currentPageIndex + 1} de ${c.totalPages}"
                    else -> uiState.fileName.substringBeforeLast('.')
                }
                ReaderFooterAudioPlayer(
                    title = uiState.fileName.substringBeforeLast('.'),
                    subtitle = subtitleLabel,
                    isPlaying = uiState.isContinuousListening && !uiState.isPaused,
                    elapsedSeconds = uiState.elapsedListeningSeconds,
                    remainingBookSeconds = uiState.remainingBookSeconds,
                    remainingWords = uiState.remainingBookWords,
                    timerActive = uiState.timerActive,
                    timerRemainingSeconds = uiState.timerRemainingSeconds,
                    onPrevPage = viewModel::prevSentence,
                    onPlayPause = {
                        ensureNotificationPermission()
                        if (uiState.isContinuousListening && !uiState.isPaused) {
                            viewModel.pauseListening()
                        } else if (uiState.isPaused) {
                            viewModel.resumeListening()
                        } else {
                            viewModel.startListening(showFooter = true)
                        }
                    },
                    onNextPage = viewModel::nextSentence,
                    onStop = viewModel::stopListening,
                    onOpenTimer = { viewModel.openSheet(ReaderSheetType.TIMER) },
                    onExportAudio = { viewModel.openSheet(ReaderSheetType.EXPORT_AUDIO) },
                    onMinimize = viewModel::hideFooterPlayer,
                )
            }

            // Scrim y menú flotante rápido Aa (estilo segunda imagen)
            if (uiState.showAaPopover) {
                val scrimInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = scrimInteraction,
                            indication = null,
                            onClick = viewModel::dismissAaPopover,
                        ),
                )
            }

            AnimatedVisibility(
                visible = uiState.showAaPopover && uiState.uiBarsVisible && !uiState.showFooterPlayer,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 74.dp),
            ) {
                AaFloatingPopover(
                    format = uiState.format,
                    progressPercent = uiState.progressPercent,
                    fontSizePercent = uiState.preferences.fontSizePercent,
                    onZoomDelta = viewModel::zoom,
                    onOpenToc = { viewModel.openSheet(ReaderSheetType.TOC) },
                    onOpenSearch = { viewModel.openSheet(ReaderSheetType.SEARCH) },
                    onOpenAppearance = { viewModel.openSheet(ReaderSheetType.APPEARANCE) },
                    onCopyPage = {
                        viewModel.dismissAaPopover()
                        viewModel.copyCurrentPageText()
                    },
                    onOpenTimer = { viewModel.openSheet(ReaderSheetType.TIMER) },
                    onOpenBookmarks = { viewModel.openSheet(ReaderSheetType.BOOKMARKS) },
                    onOpenMultiCopy = { viewModel.openSheet(ReaderSheetType.MULTI_COPY) },
                    onOpenExportAudio = { viewModel.openSheet(ReaderSheetType.EXPORT_AUDIO) },
                )
            }
        }
    }

    // Hojas modales del lector
    when (uiState.activeSheet) {
        ReaderSheetType.APPEARANCE -> {
            ReaderAppearanceSheet(
                preferences = uiState.preferences,
                ttsHistory = uiState.ttsHistory,
                availableTtsEngines = uiState.availableTtsEngines,
                selectedTtsEnginePackage = uiState.selectedTtsEnginePackage,
                speechRate = uiState.speechRate,
                isRelato = uiState.format == BookFormat.MARKDOWN,
                continuousRelatosPlayback = uiState.continuousRelatosPlayback,
                onContinuousRelatosChange = viewModel::setContinuousRelatosPlayback,
                onBrightnessChange = viewModel::updateBrightness,
                onThemeSelect = viewModel::updatePaperTheme,
                onFontSelect = viewModel::updateFontOption,
                onZoomDelta = viewModel::zoom,
                onAlignSelect = viewModel::updateTextAlign,
                onFocusModeChange = viewModel::setFocusMode,
                onKeepScreenOnChange = viewModel::setKeepScreenOn,
                onOpenTtsSettings = onOpenTtsSettings,
                onOpenTimeline = { tab -> onOpenTimeline(uiState.fileName, tab) },
                onJumpToTtsHistory = viewModel::jumpToTtsHistory,
                onDeleteTtsHistory = viewModel::deleteTtsHistoryEntry,
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.TIMER -> {
            FullScreenCircularTimerOverlay(
                timerActive = uiState.timerActive,
                remainingSeconds = uiState.timerRemainingSeconds,
                onStartTimer = viewModel::startSleepTimer,
                onCancelTimer = viewModel::cancelSleepTimer,
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.EXPORT_AUDIO -> {
            val isRelatoDoc = uiState.format == BookFormat.MARKDOWN
            val scopeOptions = if (uiState.format == BookFormat.EPUB || isRelatoDoc) {
                listOf(
                    AudioExportScope.FULL_BOOK,
                    AudioExportScope.CURRENT_CHAPTER,
                    AudioExportScope.CURRENT_PAGE,
                )
            } else {
                listOf(
                    AudioExportScope.FULL_BOOK,
                    AudioExportScope.CURRENT_PAGE,
                )
            }
            val defaultTitle = uiState.fileName.substringBeforeLast('.')
            ExportAudioDialog(
                initialTitle = defaultTitle,
                defaultFormat = uiState.defaultAudioFormat,
                showScopeSelector = true,
                availableScopes = scopeOptions,
                defaultScope = AudioExportScope.FULL_BOOK,
                isRelato = isRelatoDoc,
                onConfirm = { title, format, scope ->
                    ensureNotificationPermission()
                    viewModel.exportToAudio(title, format, scope)
                },
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.TOC -> {
            TocSheet(
                entries = uiState.tocEntries,
                onSelect = viewModel::selectTocEntry,
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.BOOKMARKS -> {
            BookmarksSheet(
                bookmarks = uiState.bookmarks,
                onAddBookmark = viewModel::addBookmark,
                onSelectBookmark = viewModel::jumpToBookmark,
                onDeleteBookmark = viewModel::deleteBookmark,
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.SEARCH -> {
            ReaderSearchSheet(
                query = uiState.searchQuery,
                isSearching = uiState.isSearching,
                results = uiState.searchResults,
                onQueryChange = viewModel::onSearchQueryChange,
                onSearch = viewModel::performSearch,
                onSelectHit = { hit -> viewModel.selectSearchHit(hit.chapterIndex, hit.pageNumber) },
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.MULTI_COPY -> {
            val chapters = (uiState.content as? ReaderContentState.EpubReady)?.chapters.orEmpty()
            MultiCopyChaptersSheet(
                chapters = chapters,
                onCopySelected = viewModel::copyChapters,
                onDismiss = viewModel::closeSheet,
            )
        }
        ReaderSheetType.NONE -> Unit
    }
}

@Composable
private fun EpubReaderViewport(
    content: ReaderContentState.EpubReady,
    preferences: ReaderPreferences,
    highlightedChapterIndex: Int?,
    highlightedPageIndex: Int?,
    highlightedSentenceIndex: Int?,
    isTtsActive: Boolean,
    onSentenceTap: (Int) -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onToggleBars: () -> Unit,
) {
    val paper = preferences.paperTheme
    val fontScale = preferences.fontSizePercent / 100f
    val bodyFontSize = (17f * fontScale).sp
    val bodyLineHeight = (27f * fontScale).sp
    val align = when (preferences.textAlign) {
        ReaderTextAlign.START -> TextAlign.Start
        ReaderTextAlign.JUSTIFY -> TextAlign.Justify
        ReaderTextAlign.CENTER -> TextAlign.Center
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    val isCurrentPageHighlighted = isTtsActive &&
        highlightedSentenceIndex != null &&
        highlightedChapterIndex == content.currentPage.chapterIndex &&
        highlightedPageIndex == content.currentPage.pageInChapter

    val blockSentenceMeta = remember(content.currentPage.blocks) {
        var cursor = 0
        content.currentPage.blocks.map { block ->
            val blockText = when (block) {
                is EpubBlock.Heading -> block.text
                is EpubBlock.Paragraph -> block.text
                is EpubBlock.Quote -> block.text
                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
            }
            if (blockText.isNullOrBlank()) {
                cursor to emptyList()
            } else {
                val ranges = TtsTextProcessor.findSentenceRanges(blockText)
                val baseIdx = cursor
                cursor += ranges.size
                baseIdx to ranges
            }
        }
    }

    LaunchedEffect(content.currentPage.chapterIndex, content.currentPage.pageInChapter) {
        scrollState.scrollTo(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(onPrevPage, onNextPage, onToggleBars) {
                detectTapGestures { offset ->
                    val width = viewportSize.width.toFloat().coerceAtLeast(1f)
                    val xRatio = offset.x / width
                    when {
                        xRatio < 0.22f -> onPrevPage()
                        xRatio > 0.78f -> onNextPage()
                        else -> onToggleBars()
                    }
                }
            }
            .pointerInput(onPrevPage, onNextPage) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumulated = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccumulated += dragAmount },
                    onDragEnd = {
                        if (dragAccumulated < -110f) onNextPage()
                        else if (dragAccumulated > 110f) onPrevPage()
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(top = 56.dp, bottom = 96.dp, start = 24.dp, end = 24.dp),
        ) {
            Text(
                text = content.currentPage.chapterTitle,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = preferences.fontOption.fontFamily,
                fontWeight = FontWeight.SemiBold,
                color = paper.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Página ${content.currentPage.pageInChapter + 1} de ${content.currentPage.totalPagesInChapter}",
                style = MaterialTheme.typography.labelSmall,
                color = paper.secondaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 22.dp),
            )

            content.currentPage.blocks.forEachIndexed { blockIdx, block ->
                val (baseSentenceIdx, sentenceRanges) = blockSentenceMeta[blockIdx]
                when (block) {
                    is EpubBlock.Heading -> {
                        val annotated = remember(block.text, isCurrentPageHighlighted, highlightedSentenceIndex, paper.accent) {
                            buildHighlightedText(
                                text = block.text,
                                sentenceRanges = sentenceRanges,
                                baseSentenceIdx = baseSentenceIdx,
                                activeSentenceIdx = if (isCurrentPageHighlighted) highlightedSentenceIndex else null,
                                highlightColor = paper.accent.copy(alpha = 0.28f),
                                dropCapScale = null,
                            )
                        }
                        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = annotated,
                            fontFamily = preferences.fontOption.fontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = ((22 - block.level).coerceAtLeast(18) * fontScale).sp,
                            lineHeight = (28 * fontScale).sp,
                            color = paper.text,
                            textAlign = if (preferences.textAlign == ReaderTextAlign.CENTER) {
                                TextAlign.Center
                            } else {
                                TextAlign.Start
                            },
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .sentenceTapModifier(
                                    enabled = isTtsActive,
                                    sentenceRanges = sentenceRanges,
                                    baseSentenceIdx = baseSentenceIdx,
                                    layoutProvider = { layoutResult },
                                    onSentenceTap = onSentenceTap,
                                    onPrevPage = onPrevPage,
                                    onNextPage = onNextPage,
                                    onToggleBars = onToggleBars,
                                )
                                .padding(top = 10.dp, bottom = 10.dp),
                        )
                    }
                    is EpubBlock.Paragraph -> {
                        val showDropCap = block.isFirstInChapter &&
                            content.currentPage.pageInChapter == 0 &&
                            block.text.length > 1
                        val annotated = remember(
                            block.text,
                            showDropCap,
                            fontScale,
                            isCurrentPageHighlighted,
                            highlightedSentenceIndex,
                            paper.accent,
                        ) {
                            buildHighlightedText(
                                text = block.text,
                                sentenceRanges = sentenceRanges,
                                baseSentenceIdx = baseSentenceIdx,
                                activeSentenceIdx = if (isCurrentPageHighlighted) highlightedSentenceIndex else null,
                                highlightColor = paper.accent.copy(alpha = 0.28f),
                                dropCapScale = if (showDropCap) (36f * fontScale) else null,
                            )
                        }
                        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = annotated,
                            fontFamily = preferences.fontOption.fontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            color = paper.text,
                            textAlign = align,
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .sentenceTapModifier(
                                    enabled = isTtsActive,
                                    sentenceRanges = sentenceRanges,
                                    baseSentenceIdx = baseSentenceIdx,
                                    layoutProvider = { layoutResult },
                                    onSentenceTap = onSentenceTap,
                                    onPrevPage = onPrevPage,
                                    onNextPage = onNextPage,
                                    onToggleBars = onToggleBars,
                                )
                                .padding(bottom = 12.dp),
                        )
                    }
                    is EpubBlock.Quote -> {
                        val annotated = remember(block.text, isCurrentPageHighlighted, highlightedSentenceIndex, paper.accent) {
                            buildHighlightedText(
                                text = block.text,
                                sentenceRanges = sentenceRanges,
                                baseSentenceIdx = baseSentenceIdx,
                                activeSentenceIdx = if (isCurrentPageHighlighted) highlightedSentenceIndex else null,
                                highlightColor = paper.accent.copy(alpha = 0.28f),
                                dropCapScale = null,
                            )
                        }
                        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = annotated,
                            fontFamily = preferences.fontOption.fontFamily,
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Italic,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            color = paper.secondaryText,
                            textAlign = align,
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .sentenceTapModifier(
                                    enabled = isTtsActive,
                                    sentenceRanges = sentenceRanges,
                                    baseSentenceIdx = baseSentenceIdx,
                                    layoutProvider = { layoutResult },
                                    onSentenceTap = onSentenceTap,
                                    onPrevPage = onPrevPage,
                                    onNextPage = onNextPage,
                                    onToggleBars = onToggleBars,
                                )
                                .padding(start = 16.dp, top = 6.dp, bottom = 12.dp),
                        )
                    }
                    is EpubBlock.ImageAsset -> {
                        val bitmap = remember(block.zipPath) {
                            BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)
                                ?.asImageBitmap()
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "Ilustración del capítulo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                    is EpubBlock.RemoteImage -> {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(block.url)
                                .apply {
                                    if (!content.sourceUrl.isNullOrBlank()) {
                                        addHeader("Referer", content.sourceUrl)
                                    }
                                }
                                .crossfade(false)
                                .build(),
                            contentDescription = block.alt.ifBlank { "Imagen del relato" },
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                }
            }

            if (content.isLastPageOfBook && !content.sourceUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    onClick = { runCatching { uriHandler.openUri(content.sourceUrl) } },
                    shape = RoundedCornerShape(14.dp),
                    color = paper.accent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, paper.accent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("relato_source_link_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = paper.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fuente original",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = paper.accent,
                            )
                            Text(
                                text = content.sourceUrl,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = TextDecoration.Underline,
                                ),
                                color = paper.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildHighlightedText(
    text: String,
    sentenceRanges: List<IntRange>,
    baseSentenceIdx: Int,
    activeSentenceIdx: Int?,
    highlightColor: Color,
    dropCapScale: Float?,
): AnnotatedString = buildAnnotatedString {
    if (dropCapScale != null && text.isNotEmpty()) {
        withStyle(SpanStyle(fontSize = dropCapScale.sp, fontWeight = FontWeight.Normal)) {
            append(text.first())
        }
        append(text.drop(1))
    } else {
        append(text)
    }
    if (activeSentenceIdx != null) {
        val localIdx = activeSentenceIdx - baseSentenceIdx
        if (localIdx in sentenceRanges.indices) {
            val r = sentenceRanges[localIdx]
            addStyle(
                style = SpanStyle(
                    background = highlightColor,
                    fontWeight = FontWeight.Medium,
                ),
                start = r.first.coerceIn(0, text.length),
                end = (r.last + 1).coerceIn(0, text.length),
            )
        }
    }
}

private fun Modifier.sentenceTapModifier(
    enabled: Boolean,
    sentenceRanges: List<IntRange>,
    baseSentenceIdx: Int,
    layoutProvider: () -> TextLayoutResult?,
    onSentenceTap: (Int) -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onToggleBars: () -> Unit,
): Modifier {
    if (!enabled) return this
    return this.pointerInput(sentenceRanges, baseSentenceIdx, onSentenceTap, onPrevPage, onNextPage, onToggleBars) {
        detectTapGestures { offset ->
            val layout = layoutProvider()
            if (layout != null) {
                val w = layout.size.width.toFloat().coerceAtLeast(1f)
                when {
                    offset.x < w * 0.06f -> {
                        onPrevPage()
                        return@detectTapGestures
                    }
                    offset.x > w * 0.94f -> {
                        onNextPage()
                        return@detectTapGestures
                    }
                }
                val charOffset = layout.getOffsetForPosition(offset)
                val localIdx = sentenceRanges.indexOfFirst { r -> charOffset in r.first..(r.last + 1) }
                if (localIdx >= 0) {
                    onSentenceTap(baseSentenceIdx + localIdx)
                    return@detectTapGestures
                }
            }
            onToggleBars()
        }
    }
}

@Composable
private fun PdfReaderViewport(
    content: ReaderContentState.PdfReady,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onToggleBars: () -> Unit,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(content.currentPageIndex) {
        zoom = 1f
        offset = Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 3.5f)
                    zoom = nextZoom
                    offset = if (nextZoom > 1f) {
                        offset + pan
                    } else {
                        Offset.Zero
                    }
                }
            }
            .pointerInput(zoom, onPrevPage, onNextPage, onToggleBars) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = if (zoom > 1.2f) 1f else 2f
                        if (zoom == 1f) offset = Offset.Zero
                    },
                    onTap = { tap ->
                        if (zoom <= 1.05f) {
                            val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                            val ratio = tap.x / w
                            when {
                                ratio < 0.22f -> onPrevPage()
                                ratio > 0.78f -> onNextPage()
                                else -> onToggleBars()
                            }
                        } else {
                            onToggleBars()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = content.pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Página ${content.currentPageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
        }
    }
}

@Composable
private fun ComicReaderViewport(
    content: ReaderContentState.ComicReady,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onToggleBars: () -> Unit,
) {
    val context = LocalContext.current
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(content.currentPageIndex) {
        zoom = 1f
        offset = Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 3.5f)
                    zoom = nextZoom
                    offset = if (nextZoom > 1f) offset + pan else Offset.Zero
                }
            }
            .pointerInput(zoom, onPrevPage, onNextPage, onToggleBars) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = if (zoom > 1.2f) 1f else 2f
                        if (zoom == 1f) offset = Offset.Zero
                    },
                    onTap = { tap ->
                        if (zoom <= 1.05f) {
                            val w = viewportSize.width.toFloat().coerceAtLeast(1f)
                            val ratio = tap.x / w
                            when {
                                ratio < 0.22f -> onPrevPage()
                                ratio > 0.78f -> onNextPage()
                                else -> onToggleBars()
                            }
                        } else {
                            onToggleBars()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (content.pageFile != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(content.pageFile)
                    .crossfade(false)
                    .build(),
                contentDescription = "Página de cómic ${content.currentPageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = offset.x,
                        translationY = offset.y,
                        rotationZ = content.rotationDegrees,
                    ),
            )
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    format: BookFormat,
    paperBackground: Color,
    paperText: Color,
    onBack: () -> Unit,
    onSearchClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onTocClick: () -> Unit,
    onCopyClick: () -> Unit,
    onMultiCopyClick: () -> Unit,
    onExportAudioClick: () -> Unit,
) {
    var moreExpanded by remember { mutableStateOf(false) }

    Surface(
        color = paperBackground.copy(alpha = 0.92f),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("reader_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = paperText,
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = paperText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (format == BookFormat.EPUB || format == BookFormat.PDF || format == BookFormat.MARKDOWN) {
                IconButton(
                    onClick = onSearchClick,
                    modifier = Modifier.testTag("reader_search_button"),
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Buscar", tint = paperText)
                }
            }

            IconButton(
                onClick = onBookmarksClick,
                modifier = Modifier.testTag("reader_bookmarks_button"),
            ) {
                Icon(Icons.Default.BookmarkBorder, contentDescription = "Marcadores", tint = paperText)
            }

            IconButton(
                onClick = onTocClick,
                modifier = Modifier.testTag("reader_toc_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Índice", tint = paperText)
            }

            if (format == BookFormat.EPUB || format == BookFormat.PDF || format == BookFormat.MARKDOWN) {
                Box {
                    IconButton(onClick = { moreExpanded = true }) {
                        Icon(
                            Icons.Default.MoreHoriz,
                            contentDescription = "Más herramientas",
                            tint = paperText,
                        )
                    }
                    DropdownMenu(
                        expanded = moreExpanded,
                        onDismissRequest = { moreExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Exportar / Grabar a audio") },
                            leadingIcon = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                            onClick = {
                                moreExpanded = false
                                onExportAudioClick()
                            },
                            modifier = Modifier.testTag("reader_export_audio_menu"),
                        )
                        DropdownMenuItem(
                            text = { Text("Copiar texto de página") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = {
                                moreExpanded = false
                                onCopyClick()
                            },
                        )
                        if (format == BookFormat.EPUB || format == BookFormat.MARKDOWN) {
                            DropdownMenuItem(
                                text = { Text("Copiar múltiples capítulos") },
                                leadingIcon = { Icon(Icons.Default.LibraryBooks, contentDescription = null) },
                                onClick = {
                                    moreExpanded = false
                                    onMultiCopyClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderFloatingPillBar(
    format: BookFormat,
    progressPercent: Float,
    isListening: Boolean,
    timerActive: Boolean,
    timerRemainingSeconds: Int,
    onOpenTimer: () -> Unit,
    onToggleTts: () -> Unit,
    onLongPressListen: () -> Unit,
    onOpenAppearance: () -> Unit,
    onToggleAaPopover: () -> Unit,
    onRotateComic: () -> Unit,
    onFullscreenToggle: () -> Unit,
) {
    val pct = (progressPercent * 100f).roundToInt().coerceIn(0, 100)
    val pillBg = Color(0xFF111113)
    val leftLabel = remember(timerActive, timerRemainingSeconds, pct) {
        if (timerActive && timerRemainingSeconds > 0) {
            val hrs = timerRemainingSeconds / 3600
            val mins = (timerRemainingSeconds % 3600) / 60
            val secs = timerRemainingSeconds % 60
            if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)
        } else {
            "$pct%"
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Píldora izquierda de reloj / temporizador (abre temporizador circular)
        Surface(
            onClick = onOpenTimer,
            color = if (timerActive) Color(0xFFFF6D00) else pillBg,
            shape = RoundedCornerShape(50),
            shadowElevation = 6.dp,
            modifier = Modifier
                .height(46.dp)
                .testTag("reader_timer_button"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = "Temporizador de apagado",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = leftLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Píldora central Leer | Escuchar
        if (format == BookFormat.EPUB || format == BookFormat.PDF || format == BookFormat.MARKDOWN) {
            Surface(
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 6.dp,
                modifier = Modifier.height(46.dp),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { if (isListening) onToggleTts() },
                        color = if (!isListening) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("reader_read_button"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "Leer",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!isListening) pillBg else Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Surface(
                        color = if (isListening) Color.White else Color.Transparent,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .combinedClickable(
                                onClick = onToggleTts,
                                onLongClick = onLongPressListen,
                            )
                            .testTag("reader_listen_button"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "Escuchar",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isListening) pillBg else Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Botón circular del sol (brillo, tema, motor TTS y registro de escucha)
        Surface(
            onClick = onOpenAppearance,
            color = pillBg,
            shape = CircleShape,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(46.dp)
                .testTag("reader_theme_button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.WbSunny,
                    contentDescription = "Ajustes y registro de escucha",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Botón circular tipografía Aa (abre menú rápido Aa) o Rotar (Cómics)
        if (format == BookFormat.CBZ || format == BookFormat.CBR) {
            Surface(
                onClick = onRotateComic,
                color = pillBg,
                shape = CircleShape,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(46.dp)
                    .testTag("reader_rotate_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.RotateRight,
                        contentDescription = "Rotar 90°",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Surface(
                onClick = onFullscreenToggle,
                color = pillBg,
                shape = CircleShape,
                shadowElevation = 6.dp,
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = "Pantalla completa",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            Surface(
                onClick = onToggleAaPopover,
                color = pillBg,
                shape = CircleShape,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(46.dp)
                    .testTag("reader_typography_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Aa",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderFooterAudioPlayer(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    elapsedSeconds: Int,
    remainingBookSeconds: Int,
    remainingWords: Int,
    timerActive: Boolean,
    timerRemainingSeconds: Int,
    onPrevPage: () -> Unit,
    onPlayPause: () -> Unit,
    onNextPage: () -> Unit,
    onStop: () -> Unit,
    onOpenTimer: () -> Unit,
    onExportAudio: () -> Unit,
    onMinimize: () -> Unit,
) {
    val pillBg = Color(0xFF111113)
    val elapsedLabel = TtsTextProcessor.formatDurationClock(elapsedSeconds)
    val remainingLabel = TtsTextProcessor.formatRemainingHuman(remainingBookSeconds)

    Surface(
        color = pillBg,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 540.dp)
            .testTag("reader_footer_audio_player"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Fila superior: Título / capítulo + botones minimizar y exportar audio
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onExportAudio,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_export_audio"),
                ) {
                    Icon(
                        imageVector = Icons.Default.AudioFile,
                        contentDescription = "Convertir a audio",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_minimize"),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimizar reproductor",
                        tint = Color.White,
                    )
                }
            }

            // Fila de tiempos: tiempo transcurrido en el player vs tiempo restante estimado del libro
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Llevas: $elapsedLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.testTag("footer_player_elapsed"),
                )
                Text(
                    text = if (remainingWords > 0) {
                        "Falta: ~$remainingLabel ($remainingWords pal.)"
                    } else {
                        "Falta: ~$remainingLabel"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFFFB74D),
                    modifier = Modifier.testTag("footer_player_remaining"),
                )
            }

            // Controles de transporte estilo píldora oscura (Anterior, Play/Pausa, Siguiente, Temporizador, Detener)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onOpenTimer,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_timer"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = if (timerActive && timerRemainingSeconds > 0) {
                            "Temporizador (${TtsTextProcessor.formatDurationClock(timerRemainingSeconds)})"
                        } else {
                            "Temporizador de apagado"
                        },
                        tint = if (timerActive) Color(0xFFFF6D00) else Color.White,
                    )
                }

                IconButton(
                    onClick = onPrevPage,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_prev"),
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Frase anterior",
                        tint = Color.White,
                    )
                }

                Surface(
                    onClick = onPlayPause,
                    color = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("footer_player_play_pause"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Reanudar",
                            tint = pillBg,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onNextPage,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_next"),
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Frase siguiente",
                        tint = Color.White,
                    )
                }

                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("footer_player_stop"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Detener lectura",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun AaFloatingPopover(
    format: BookFormat,
    progressPercent: Float,
    fontSizePercent: Int,
    onZoomDelta: (Int) -> Unit,
    onOpenToc: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAppearance: () -> Unit,
    onCopyPage: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenMultiCopy: () -> Unit,
    onOpenExportAudio: () -> Unit,
) {
    val pct = (progressPercent * 100f).roundToInt().coerceIn(0, 100)
    val pillBg = Color(0xFFECECEE)
    val darkBg = Color(0xFF1F1F22)
    val darkText = Color(0xFF1C1C1E)

    Column(
        modifier = Modifier
            .width(248.dp)
            .testTag("aa_floating_popover"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        // Control directo de tamaño de texto A- / % / A+
        Surface(
            color = pillBg,
            shape = RoundedCornerShape(50),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { onZoomDelta(-1) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("popover_font_smaller"),
                ) {
                    Text(
                        text = "A-",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = darkText,
                    )
                }
                Text(
                    text = if (format == BookFormat.EPUB || format == BookFormat.MARKDOWN) "$fontSizePercent%" else "Zoom",
                    style = MaterialTheme.typography.labelLarge,
                    color = darkText,
                    fontWeight = FontWeight.Medium,
                )
                IconButton(
                    onClick = { onZoomDelta(1) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("popover_font_larger"),
                ) {
                    Text(
                        text = "A+",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = darkText,
                    )
                }
            }
        }

        // Píldora de Contenido con barra de progreso integrada (estilo imagen de referencia)
        Surface(
            onClick = onOpenToc,
            color = darkBg,
            shape = RoundedCornerShape(50),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("popover_contents_button"),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val fraction = (progressPercent).coerceIn(0f, 1f)
                if (fraction > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction.coerceAtLeast(0.08f))
                            .background(pillBg.copy(alpha = 0.22f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Contenido · $pct%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = "Contenido",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Píldora Buscar en el libro
        Surface(
            onClick = onOpenSearch,
            color = pillBg,
            shape = RoundedCornerShape(50),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("popover_search_button"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Buscar en el libro",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = darkText,
                )
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Buscar en el libro",
                    tint = darkText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Píldora Temas y ajustes Aa
        Surface(
            onClick = onOpenAppearance,
            color = pillBg,
            shape = RoundedCornerShape(50),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("popover_themes_button"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Temas y ajustes",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = darkText,
                )
                Text(
                    text = "Aa",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = darkText,
                )
            }
        }

        // Fila inferior de botones rápidos (Copiar, Temporizador, Marcadores, Multicopia)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = onCopyPage,
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("popover_copy_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copiar texto de página",
                        tint = darkText,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            Surface(
                onClick = onOpenTimer,
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("popover_timer_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Temporizador de apagado",
                        tint = darkText,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            Surface(
                onClick = onOpenBookmarks,
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("popover_bookmarks_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.BookmarkBorder,
                        contentDescription = "Marcadores",
                        tint = darkText,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            Surface(
                onClick = onOpenExportAudio,
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("popover_export_audio_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AudioFile,
                        contentDescription = "Exportar a audio",
                        tint = darkText,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            if (format == BookFormat.EPUB || format == BookFormat.MARKDOWN) {
                Surface(
                    onClick = onOpenMultiCopy,
                    color = pillBg,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("popover_multicopy_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.LibraryBooks,
                            contentDescription = "Copiar múltiples capítulos",
                            tint = darkText,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}


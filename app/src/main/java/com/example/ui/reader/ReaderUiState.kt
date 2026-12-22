package com.example.ui.reader

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.example.data.model.AudioExportFormat
import com.example.data.model.AudioExportState
import com.example.data.model.BookFormat
import com.example.data.model.BookmarkItem
import com.example.data.model.ReaderPreferences
import com.example.data.model.TtsEngineOption
import com.example.data.model.TtsHistoryItem
import com.example.data.reader.EpubBlock
import com.example.data.reader.EpubChapterMeta
import com.example.data.reader.ReaderSearchHit
import com.example.data.reader.TocEntry
import java.io.File

enum class ReaderSheetType {
    NONE,
    TOC,
    BOOKMARKS,
    SEARCH,
    MULTI_COPY,
    APPEARANCE,
    TIMER,
    EXPORT_AUDIO,
}

@Immutable
data class EpubPageContent(
    val chapterIndex: Int,
    val chapterTitle: String,
    val pageInChapter: Int,
    val totalPagesInChapter: Int,
    val blocks: List<EpubBlock>,
)

sealed interface ReaderContentState {
    data object Loading : ReaderContentState
    data class EpubReady(
        val bookTitle: String,
        val currentPage: EpubPageContent,
        val chapters: List<EpubChapterMeta>,
        val sourceUrl: String? = null,
        val isLastPageOfBook: Boolean = false,
        val isRelato: Boolean = false,
    ) : ReaderContentState

    data class PdfReady(
        val pageBitmap: Bitmap?,
        val currentPageIndex: Int,
        val totalPages: Int,
        val scaleFactor: Float,
    ) : ReaderContentState

    data class ComicReady(
        val pageFile: File?,
        val currentPageIndex: Int,
        val totalPages: Int,
        val rotationDegrees: Float,
    ) : ReaderContentState

    data class Error(val message: String) : ReaderContentState
}

@Immutable
data class ReaderUiState(
    val fileName: String = "",
    val format: BookFormat = BookFormat.UNKNOWN,
    val content: ReaderContentState = ReaderContentState.Loading,
    val uiBarsVisible: Boolean = true,
    val activeSheet: ReaderSheetType = ReaderSheetType.NONE,
    val showAaPopover: Boolean = false,
    val preferences: ReaderPreferences = ReaderPreferences(),
    val isSpeaking: Boolean = false,
    val isContinuousListening: Boolean = false,
    val isPaused: Boolean = false,
    val showFooterPlayer: Boolean = false,
    val highlightedChapterIndex: Int? = null,
    val highlightedPageIndex: Int? = null,
    val highlightedSentenceIndex: Int? = null,
    val continuousRelatosPlayback: Boolean = true,
    val elapsedListeningSeconds: Int = 0,
    val remainingBookSeconds: Int = 0,
    val remainingBookWords: Int = 0,
    val speechRate: Float = 1.0f,
    val progressPercent: Float = 0f,
    val tocEntries: List<TocEntry> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val ttsHistory: List<TtsHistoryItem> = emptyList(),
    val availableTtsEngines: List<TtsEngineOption> = emptyList(),
    val selectedTtsEnginePackage: String? = null,
    val defaultAudioFormat: AudioExportFormat = AudioExportFormat.MP3,
    val audioExportState: AudioExportState = AudioExportState(),
    val timerRemainingSeconds: Int = 0,
    val timerActive: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<ReaderSearchHit> = emptyList(),
    val isSearching: Boolean = false,
)

sealed interface ReaderEvent {
    data class ShowMessage(val message: String) : ReaderEvent
    data class CopyToClipboard(val text: String, val confirmationMessage: String) : ReaderEvent
}

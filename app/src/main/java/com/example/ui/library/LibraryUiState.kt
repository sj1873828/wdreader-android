package com.example.ui.library

import androidx.compose.runtime.Immutable
import com.example.data.model.AppSettings
import com.example.data.model.AudioExportState
import com.example.data.model.AudiobookGroup
import com.example.data.model.AudiobookPlaybackState
import com.example.data.model.BookItem
import com.example.data.model.ExportedAudioItem
import com.example.data.model.GlobalTtsPlaybackState
import com.example.data.model.RelatoFolder
import com.example.data.model.RelatoItem
import com.example.data.model.RelatoSearchHistoryItem
import com.example.data.model.RelatoSearchHit
import com.example.data.model.TtsActiveSessionState
import com.example.data.model.WebClipUiState

enum class LibraryViewFilter {
    MAIN,
    AUDIOBOOKS,
    RELATOS,
    SAVED,
}

@Immutable
data class BookSection(
    val id: String,
    val title: String,
    val books: List<BookItem>,
)

@Immutable
data class LibraryUiState(
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val viewFilter: LibraryViewFilter = LibraryViewFilter.MAIN,
    val searchQuery: String = "",
    val selectionMode: Boolean = false,
    val selectedFileNames: Set<String> = emptySet(),
    val sections: List<BookSection> = emptyList(),
    val audiobooks: List<AudiobookGroup> = emptyList(),
    val relatos: List<RelatoItem> = emptyList(),
    val relatoFolders: List<RelatoFolder> = emptyList(),
    val selectedRelatoFolderPath: String? = null,
    val relatoSearchHistory: List<RelatoSearchHistoryItem> = emptyList(),
    val relatoSearchResults: List<RelatoSearchHit>? = null,
    val activeRelatoSearchQuery: String = "",
    val isSearchingRelatos: Boolean = false,
    val movingRelatoTarget: RelatoItem? = null,
    val vaultUnlocked: Boolean = false,
    val showVaultDialog: Boolean = false,
    val allBooksCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val showWebDavDialog: Boolean = false,
    val isTestingWebDav: Boolean = false,
    val webDavTestStatus: String? = null,
    val showAudioSettingsDialog: Boolean = false,
    val showTimerOverlay: Boolean = false,
    val exportTargetBook: BookItem? = null,
    val exportedAudios: List<ExportedAudioItem> = emptyList(),
    val audioExportState: AudioExportState = AudioExportState(),
    val globalPlaybackState: GlobalTtsPlaybackState = GlobalTtsPlaybackState(),
    val ttsSessionState: TtsActiveSessionState = TtsActiveSessionState(),
    val audiobookPlaybackState: AudiobookPlaybackState = AudiobookPlaybackState(),
    val showCreateRelatoDialog: Boolean = false,
    val editingRelato: RelatoItem? = null,
    val createRelatoInitialTitle: String = "",
    val createRelatoInitialBody: String = "",
    val webClipState: WebClipUiState = WebClipUiState(),
    val errorMessage: String? = null,
)

sealed interface LibraryEvent {
    data class ShowMessage(val message: String) : LibraryEvent
    data class OpenBook(val book: BookItem) : LibraryEvent
    data class OpenRelato(val relato: RelatoItem) : LibraryEvent
    data class RequestExportUri(val book: BookItem) : LibraryEvent
    data class ShareMarkdownText(val title: String, val markdown: String) : LibraryEvent
    data class CopyMarkdownText(val markdown: String) : LibraryEvent
}

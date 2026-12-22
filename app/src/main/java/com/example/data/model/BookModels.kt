package com.example.data.model

import androidx.compose.runtime.Immutable
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderPaperTheme
import kotlinx.serialization.Serializable

enum class BookFormat(val label: String) {
    EPUB("EPUB"),
    PDF("PDF"),
    CBZ("CBZ"),
    CBR("CBR"),
    MARKDOWN("Markdown"),
    UNKNOWN("Archivo");

    companion object {
        fun fromFileName(name: String): BookFormat {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "epub" -> EPUB
                "pdf" -> PDF
                "cbz", "zip" -> CBZ
                "cbr", "rar" -> CBR
                "md", "markdown" -> MARKDOWN
                else -> UNKNOWN
            }
        }

        fun isSupported(name: String): Boolean {
            val fmt = fromFileName(name)
            return fmt == EPUB || fmt == PDF || fmt == CBZ || fmt == CBR
        }

        fun isMarkdownFile(name: String): Boolean = fromFileName(name) == MARKDOWN
    }
}

enum class ReaderTextAlign(val id: String) {
    START("start"),
    JUSTIFY("justify"),
    CENTER("center");

    companion object {
        fun fromId(id: String?): ReaderTextAlign =
            entries.firstOrNull { it.id == id } ?: JUSTIFY
    }
}

@Immutable
data class BookItem(
    val fileName: String,
    val remoteHref: String,
    val format: BookFormat,
    val isSaved: Boolean,
    val progress: Float,
    val isFavorite: Boolean,
    val lastReadTs: Long,
    val lastLocation: String?,
    val lastPage: Int,
    val zoomPercent: Int,
    val localFilePath: String?,
    val localCoverPath: String?,
    val remoteCoverUrl: String?,
    val fileSizeBytes: Long,
    val isHidden: Boolean = false,
)

@Immutable
data class BookmarkItem(
    val id: Long = 0,
    val bookFileName: String,
    val name: String,
    val timestamp: Long,
    val loc: String? = null,
    val page: Int? = null,
)

@Immutable
data class TtsHistoryItem(
    val id: Long = 0,
    val bookFileName: String,
    val timestamp: Long,
    val positionLabel: String,
    val excerpt: String,
    val loc: String? = null,
    val page: Int = 0,
)

@Immutable
data class TtsEngineOption(
    val packageName: String,
    val label: String,
)

@Immutable
data class WebDavConfig(
    val serverUrl: String = DEFAULT_WEBDAV_URL,
    val username: String = "",
    val password: String = "",
    val trustSelfSignedSsl: Boolean = false,
) {
    companion object {
        const val DEFAULT_WEBDAV_URL = "http://192.168.1.116/dav/apps/wdreader/"
    }
}

@Immutable
data class LibreTranslateConfig(
    val serverUrl: String = DEFAULT_URL,
    val apiKey: String = "",
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "es",
) {
    companion object {
        const val DEFAULT_URL = "http://192.168.1.116:5001/"
    }
}

@Immutable
data class ReaderPreferences(
    val paperTheme: ReaderPaperTheme = ReaderPaperTheme.PAPER_LIGHT,
    val fontOption: ReaderFontOption = ReaderFontOption.SANS_REGULAR,
    val fontSizePercent: Int = 100,
    val textAlign: ReaderTextAlign = ReaderTextAlign.JUSTIFY,
    val brightness: Float = 0.85f,
    val focusMode: Boolean = false,
    val keepScreenOn: Boolean = true,
)

@Immutable
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val postersVisible: Boolean = true,
    val ttsEnginePackage: String? = null,
    val defaultAudioFormat: AudioExportFormat = AudioExportFormat.MP3,
    val customAudioDirUri: String? = null,
    val autoSyncAudioWebDav: Boolean = true,
    val hasVaultPassword: Boolean = false,
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val libreTranslateConfig: LibreTranslateConfig = LibreTranslateConfig(),
    val readerPreferences: ReaderPreferences = ReaderPreferences(),
    val webClipOptions: WebClipOptions = WebClipOptions(),
)

// Esquema compatible con reading_progress.json de la SPA original
@Serializable
data class BookmarkDto(
    val name: String,
    val ts: Long = 0L,
    val loc: String? = null,
    val page: Int? = null,
)

@Serializable
data class BookProgressDto(
    val pct: Float = 0f,
    val fav: Boolean = false,
    val ts: Long = 0L,
    val loc: String? = null,
    val page: Int? = null,
    val zoom: Int? = null,
    val bookmarks: List<BookmarkDto> = emptyList(),
)

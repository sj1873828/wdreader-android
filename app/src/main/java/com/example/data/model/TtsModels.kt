package com.example.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class TtsChunkSizeMode(
    val label: String,
    val rangeDescription: String,
    val minChars: Int,
    val maxChars: Int,
) {
    COMPACT("Compacto", "500 - 1000 caracteres", 500, 1000),
    RECOMMENDED("Recomendado", "1000 - 2000 caracteres (~150-300 palabras)", 1000, 2000),
    LARGE("Grande", "1500 - 3000 caracteres", 1500, 3000),
}

@Immutable
data class TtsLanguageOption(
    val code: String,
    val label: String,
)

@Immutable
data class TtsVoiceOption(
    val name: String,
    val label: String,
    val localeTag: String,
    val languageCode: String,
    val isOnline: Boolean,
)

@Serializable
@Immutable
data class TtsPreferences(
    val enginePackage: String? = null,
    val languageCode: String = "",
    val selectedVoiceName: String? = null,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val chunkSizeMode: TtsChunkSizeMode = TtsChunkSizeMode.RECOMMENDED,
    val excludedPatterns: List<String> = listOf("**", "###", "---"),
    val continuousRelatosPlayback: Boolean = true,
)

enum class AudioExportFormat(
    val extension: String,
    val label: String,
    val subtitle: String,
    val mimeType: String,
) {
    MP3(
        extension = "mp3",
        label = "MP3 (Recomendado)",
        subtitle = "Compatible con prácticamente cualquier reproductor",
        mimeType = "audio/mpeg",
    ),
    WAV(
        extension = "wav",
        label = "WAV (Sin pérdida)",
        subtitle = "Audio PCM sin compresión con máxima fidelidad",
        mimeType = "audio/wav",
    ),
    M4A(
        extension = "m4a",
        label = "M4A / AAC (Alta compresión)",
        subtitle = "Codificación AAC en contenedor MP4 optimizada para móviles",
        mimeType = "audio/mp4",
    ),
    OGG(
        extension = "ogg",
        label = "OGG Vorbis",
        subtitle = "Formato de compresión libre y eficiente",
        mimeType = "audio/ogg",
    ),
    OPUS(
        extension = "opus",
        label = "OPUS (Optimizado para voz)",
        subtitle = "Códec orientado a transmisión y compresión de habla",
        mimeType = "audio/opus",
    );

    companion object {
        fun fromExtension(ext: String?): AudioExportFormat =
            entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) || it.name.equals(ext, ignoreCase = true) }
                ?: MP3
    }
}

@Immutable
data class ExportedAudioItem(
    val id: Long = 0,
    val bookFileName: String,
    val title: String,
    val format: AudioExportFormat,
    val filePath: String?,
    val fileUri: String?,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val createdAt: Long,
    val remoteSyncedPath: String?,
)

@Immutable
data class AudioExportState(
    val isExporting: Boolean = false,
    val title: String = "",
    val bookTitle: String = "",
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val progressFraction: Float = 0f,
    val statusMessage: String = "",
    val lastCompletedPath: String? = null,
    val errorMessage: String? = null,
)

@Immutable
data class GlobalTtsPlaybackState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val bookFileName: String = "",
    val bookTitle: String = "",
    val chapterLabel: String = "",
    val elapsedSeconds: Int = 0,
    val remainingBookSeconds: Int = 0,
    val remainingWords: Int = 0,
    val showFooterPlayer: Boolean = false,
    val timerActive: Boolean = false,
    val timerRemainingSeconds: Int = 0,
)

@Immutable
data class TtsActiveSessionState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val isSpeaking: Boolean = false,
    val fileName: String = "",
    val remoteHref: String = "",
    val isSaved: Boolean = false,
    val isRelato: Boolean = false,
    val format: BookFormat = BookFormat.UNKNOWN,
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val subPageIndex: Int = 0,
    val pdfPageIndex: Int = 0,
    val sentenceIndex: Int? = null,
    val showFooterPlayer: Boolean = false,
    val currentLocationLabel: String = "",
)

object TtsSupportedLanguages {
    val presets: List<TtsLanguageOption> = listOf(
        TtsLanguageOption("", "Automático (Sistema)"),
        TtsLanguageOption("es-ES", "Español (España)"),
        TtsLanguageOption("es-MX", "Español (Latinoamérica)"),
        TtsLanguageOption("ca-ES", "Catalán"),
        TtsLanguageOption("en-US", "English (US)"),
        TtsLanguageOption("en-GB", "English (UK)"),
        TtsLanguageOption("fr-FR", "Français"),
        TtsLanguageOption("de-DE", "Deutsch"),
        TtsLanguageOption("it-IT", "Italiano"),
        TtsLanguageOption("pt-PT", "Português"),
    )

    val quickExclusionChips: List<String> = listOf(
        "**",
        "*",
        "###",
        "---",
        "__",
        "~~",
        ">",
    )
}

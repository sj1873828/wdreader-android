package com.example.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class RelatoItem(
    val fileName: String,
    val title: String,
    val remoteHref: String,
    val sourceUrl: String? = null,
    val author: String? = null,
    val excerpt: String? = null,
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val updatedAt: Long = 0L,
    val progress: Float = 0f,
    val lastLocation: String? = null,
    val lastPage: Int = 0,
    val folderPath: String = "",
    val isHidden: Boolean = false,
)

@Immutable
data class RelatoFolder(
    val path: String,
    val name: String,
    val count: Int = 0,
)

@Serializable
@Immutable
data class RelatoSearchHit(
    val fileName: String,
    val title: String,
    val folderPath: String = "",
    val snippet: String = "",
    val matchCount: Int = 1,
)

@Immutable
data class RelatoSearchHistoryItem(
    val query: String,
    val hitCount: Int,
    val timestamp: Long,
    val results: List<RelatoSearchHit> = emptyList(),
)

@Immutable
data class WebClipOptions(
    val includeFrontMatter: Boolean = true,
    val includeClippedFrom: Boolean = false,
    val includeExcerpt: Boolean = false,
    val includeTitleHeading: Boolean = true,
)

@Immutable
data class ParsedWebArticle(
    val url: String,
    val title: String,
    val author: String? = null,
    val excerpt: String? = null,
    val bodyMarkdown: String,
    val createdIso: String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()),
) {
    fun assembleMarkdown(options: WebClipOptions): String = buildString {
        if (options.includeFrontMatter) {
            appendLine("---")
            appendLine("created: $createdIso")
            appendLine("source: $url")
            author?.takeIf { it.isNotBlank() }?.let { auth ->
                val cleanAuthor = auth.replace("\n", " ").trim()
                appendLine("author: $cleanAuthor")
            }
            appendLine("---")
            appendLine()
        }

        if (options.includeTitleHeading && title.isNotBlank()) {
            appendLine("# ${title.trim()}")
            appendLine()
        }

        if (options.includeClippedFrom && url.isNotBlank()) {
            appendLine("Clipped from: $url")
            appendLine()
        }

        if (options.includeExcerpt && !excerpt.isNullOrBlank()) {
            appendLine("## Excerpt")
            excerpt.trim().lines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) appendLine("> $trimmed")
            }
            appendLine()
        }

        append(bodyMarkdown.trim())
        appendLine()
    }
}

@Immutable
data class WebClipUiState(
    val isVisible: Boolean = false,
    val urlInput: String = "",
    val isLoading: Boolean = false,
    val article: ParsedWebArticle? = null,
    val editedMarkdown: String = "",
    val isUserEdited: Boolean = false,
    val showPreview: Boolean = true,
    val options: WebClipOptions = WebClipOptions(),
    val selectedFolderPath: String = "",
    val errorMessage: String? = null,
)

@Immutable
data class SharedStreamItem(
    val uriString: String,
    val mimeType: String? = null,
)

@Immutable
data class SharedIncomingPayload(
    val id: Long,
    val text: String = "",
    val subject: String? = null,
    val streamItems: List<SharedStreamItem> = emptyList(),
    val mimeTypeHint: String? = null,
)

sealed interface SharedImportOutcome {
    data class Book(val book: BookItem) : SharedImportOutcome
    data class Relato(val relato: RelatoItem) : SharedImportOutcome
}


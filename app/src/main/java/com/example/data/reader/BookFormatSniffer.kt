package com.example.data.reader

import com.example.data.audio.AudioExportHelper
import com.example.data.model.BookFormat
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

object BookFormatSniffer {

    private val unsafeCharsRegex = Regex("""[/\\:*?"<>|\p{Cntrl}]+""")
    private val whitespaceRegex = Regex("""\s+""")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

    fun sanitizeFileName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(unsafeCharsRegex, "_")
            .replace(whitespaceRegex, " ")
            .trim(' ', '_', '.')
            .take(180)
            .trim(' ', '_', '.')
    }

    fun fromMimeType(mimeType: String?): BookFormat {
        val clean = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return BookFormat.UNKNOWN
        return when (clean) {
            "application/pdf", "application/x-pdf" -> BookFormat.PDF
            "application/epub+zip", "application/epub" -> BookFormat.EPUB
            "application/x-cbz", "application/vnd.comicbook+zip", "application/zip", "application/x-zip-compressed" -> BookFormat.CBZ
            "application/x-cbr", "application/vnd.comicbook-rar", "application/x-rar-compressed", "application/vnd.rar", "application/rar" -> BookFormat.CBR
            "text/markdown", "text/x-markdown" -> BookFormat.MARKDOWN
            else -> BookFormat.UNKNOWN
        }
    }

    fun isAudioMimeOrFileName(fileName: String?, mimeType: String?): Boolean {
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleanMime.startsWith("audio/")) return true
        return !fileName.isNullOrBlank() && AudioExportHelper.isAudioFileName(fileName)
    }

    fun isMarkdownOrPlainTextMime(mimeType: String?): Boolean {
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return cleanMime == "text/markdown" ||
            cleanMime == "text/x-markdown" ||
            cleanMime == "text/plain"
    }

    fun sniffFileFormat(file: File): BookFormat {
        if (!file.exists() || file.length() < 4L) return BookFormat.UNKNOWN
        val header = ByteArray(16)
        val readCount = runCatching {
            file.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        if (readCount < 4) return BookFormat.UNKNOWN

        // %PDF-
        if (header[0] == 0x25.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x44.toByte() &&
            header[3] == 0x46.toByte()
        ) {
            return BookFormat.PDF
        }

        // Rar! (RAR4 / RAR5)
        if (header[0] == 0x52.toByte() &&
            header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() &&
            header[3] == 0x21.toByte()
        ) {
            return BookFormat.CBR
        }

        // PK\x03\x04 or PK\x05\x06 (ZIP -> EPUB o CBZ)
        if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
            return sniffZipContainer(file)
        }

        return BookFormat.UNKNOWN
    }

    private fun sniffZipContainer(file: File): BookFormat {
        return runCatching {
            ZipFile(file).use { zip ->
                val mimetypeEntry = zip.getEntry("mimetype")
                if (mimetypeEntry != null) {
                    val mime = zip.getInputStream(mimetypeEntry).bufferedReader().use { it.readText() }
                    if (mime.contains("epub", ignoreCase = true)) {
                        return@use BookFormat.EPUB
                    }
                }
                if (zip.getEntry("META-INF/container.xml") != null) {
                    return@use BookFormat.EPUB
                }
                val entries = zip.entries()
                var hasImages = false
                var hasOpf = false
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val nameLower = entry.name.lowercase(Locale.ROOT)
                    if (nameLower.endsWith(".opf")) {
                        hasOpf = true
                        break
                    }
                    val ext = nameLower.substringAfterLast('.', "")
                    if (ext in imageExtensions) {
                        hasImages = true
                    }
                }
                when {
                    hasOpf -> BookFormat.EPUB
                    hasImages -> BookFormat.CBZ
                    else -> BookFormat.UNKNOWN
                }
            }
        }.getOrDefault(BookFormat.UNKNOWN)
    }

    fun resolveBookOrMarkdownFormat(
        displayName: String?,
        mimeType: String?,
        file: File,
    ): BookFormat {
        val byName = BookFormat.fromFileName(displayName.orEmpty())
        val sniffed = sniffFileFormat(file)

        // Si el archivo tiene firma binaria clara (PDF, EPUB, CBZ, CBR), priorizar ZIP real sobre extensión genérica .zip
        if (sniffed == BookFormat.EPUB || sniffed == BookFormat.PDF || sniffed == BookFormat.CBR) {
            return sniffed
        }
        if (byName != BookFormat.UNKNOWN) {
            return byName
        }
        if (sniffed != BookFormat.UNKNOWN) {
            return sniffed
        }
        val byMime = fromMimeType(mimeType)
        if (byMime != BookFormat.UNKNOWN) {
            return byMime
        }
        if (isMarkdownOrPlainTextMime(mimeType) || displayName?.endsWith(".txt", ignoreCase = true) == true) {
            return BookFormat.MARKDOWN
        }
        return BookFormat.UNKNOWN
    }

    fun ensureExtension(cleanName: String, format: BookFormat, fallbackTimestamp: Long = System.currentTimeMillis()): String {
        val ext = when (format) {
            BookFormat.EPUB -> "epub"
            BookFormat.PDF -> "pdf"
            BookFormat.CBZ -> "cbz"
            BookFormat.CBR -> "cbr"
            BookFormat.MARKDOWN -> "md"
            BookFormat.UNKNOWN -> return cleanName.ifBlank { "archivo_$fallbackTimestamp" }
        }
        val base = cleanName.ifBlank { "libro_$fallbackTimestamp" }
        val existingFormat = BookFormat.fromFileName(base)
        return when {
            existingFormat == format -> base
            existingFormat != BookFormat.UNKNOWN -> {
                val stripped = base.substringBeforeLast('.')
                "${stripped.ifBlank { "libro_$fallbackTimestamp" }}.$ext"
            }
            else -> "$base.$ext"
        }
    }
}

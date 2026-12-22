package com.example.data.markdown

import com.example.data.reader.EpubBlock
import com.example.data.reader.EpubBookMetadata
import com.example.data.reader.EpubChapterMeta
import com.example.data.reader.TocEntry
import com.example.data.tts.TtsTextProcessor

data class ParsedMarkdownDocument(
    val metadata: EpubBookMetadata,
    val chaptersBlocks: List<List<EpubBlock>>,
    val wordCountsPerChapter: List<Int>,
    val plainText: String,
    val sourceUrl: String?,
    val author: String?,
    val excerpt: String?,
)

object MarkdownParser {

    private val headingRegex = Regex("^(#{1,6})\\s+(.+)$")
    private val linkedImageRegex = Regex("\\[!\\[([^\\]]*)]\\(([^)]+)\\)]\\([^)]+\\)")
    private val imageRegex = Regex("!\\[([^\\]]*)]\\(([^)]+)\\)")
    private val linkRegex = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
    private val inlineDecorationRegex = Regex("(\\*\\*|__|~~|\\*|_)(.*?)\\1")
    private val inlineCodeRegex = Regex("`([^`]+)`")
    private val orderedListRegex = Regex("^(\\d+)\\.\\s+(.+)$")

    fun parseForReader(rawMarkdown: String, fallbackTitle: String): ParsedMarkdownDocument {
        val (frontMatter, bodyText) = splitFrontMatter(rawMarkdown)
        val lines = bodyText.lines()

        var docTitle = fallbackTitle
        val author = frontMatter["author"]
        var sourceUrl = frontMatter["source"]?.takeIf { it.isNotBlank() }
        var excerpt: String? = null

        val chapterTitles = mutableListOf<String>()
        val chapterBlockLists = mutableListOf<MutableList<EpubBlock>>()

        fun startChapter(title: String) {
            chapterTitles.add(title)
            chapterBlockLists.add(mutableListOf())
        }

        var inCodeBlock = false
        var skippingExcerptQuote = false
        val codeBuffer = mutableListOf<String>()
        val paragraphBuffer = mutableListOf<String>()
        val quoteBuffer = mutableListOf<String>()

        fun currentBlocks(): MutableList<EpubBlock> {
            if (chapterBlockLists.isEmpty()) {
                startChapter(docTitle)
            }
            return chapterBlockLists.last()
        }

        fun flushParagraph() {
            if (paragraphBuffer.isEmpty()) return
            val rawJoined = paragraphBuffer.joinToString(" ").trim()
            paragraphBuffer.clear()
            if (rawJoined.isBlank()) return

            // Desenvolver imágenes enlazadas [![alt](img)](link) en ![alt](img)
            val joined = linkedImageRegex.replace(rawJoined) { mr ->
                "![${mr.groupValues[1]}](${mr.groupValues[2]})"
            }

            // Detectar imágenes ![alt](url) embebidas dentro del párrafo y dividir en texto + RemoteImage
            val matches = imageRegex.findAll(joined).toList()
            if (matches.isEmpty()) {
                val cleaned = cleanInlineMarkdown(joined)
                if (cleaned.isNotBlank()) {
                    val target = currentBlocks()
                    val isFirst = target.none { it is EpubBlock.Paragraph }
                    target.add(EpubBlock.Paragraph(cleaned, isFirstInChapter = isFirst))
                }
            } else {
                var cursor = 0
                for (match in matches) {
                    val before = joined.substring(cursor, match.range.first).trim()
                    if (before.isNotBlank()) {
                        val cleanedBefore = cleanInlineMarkdown(before)
                        if (cleanedBefore.isNotBlank()) {
                            val target = currentBlocks()
                            val isFirst = target.none { it is EpubBlock.Paragraph }
                            target.add(EpubBlock.Paragraph(cleanedBefore, isFirstInChapter = isFirst))
                        }
                    }
                    val alt = match.groupValues[1].trim()
                    val imgUrl = extractCleanImageUrl(match.groupValues[2])
                    if (isRenderableImageUrl(imgUrl)) {
                        currentBlocks().add(EpubBlock.RemoteImage(url = imgUrl, alt = alt))
                    }
                    cursor = match.range.last + 1
                }
                val after = joined.substring(cursor).trim()
                if (after.isNotBlank()) {
                    val cleanedAfter = cleanInlineMarkdown(after)
                    if (cleanedAfter.isNotBlank()) {
                        val target = currentBlocks()
                        val isFirst = target.none { it is EpubBlock.Paragraph }
                        target.add(EpubBlock.Paragraph(cleanedAfter, isFirstInChapter = isFirst))
                    }
                }
            }
        }

        fun flushQuote() {
            if (quoteBuffer.isEmpty()) return
            val joined = cleanInlineMarkdown(quoteBuffer.joinToString("\n").trim())
            quoteBuffer.clear()
            if (joined.isNotBlank()) {
                if (skippingExcerptQuote) {
                    if (excerpt == null) excerpt = joined.take(240)
                    skippingExcerptQuote = false
                } else {
                    if (excerpt == null) excerpt = joined.take(240)
                    currentBlocks().add(EpubBlock.Quote(joined))
                }
            } else {
                skippingExcerptQuote = false
            }
        }

        fun flushCode() {
            if (codeBuffer.isEmpty()) return
            val joined = codeBuffer.joinToString("\n").trimEnd()
            codeBuffer.clear()
            if (joined.isNotBlank()) {
                currentBlocks().add(EpubBlock.Quote(joined))
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                skippingExcerptQuote = false
                flushParagraph()
                flushQuote()
                if (inCodeBlock) {
                    inCodeBlock = false
                    flushCode()
                } else {
                    inCodeBlock = true
                }
                continue
            }

            if (inCodeBlock) {
                codeBuffer.add(rawLine)
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                flushQuote()
                continue
            }

            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                flushParagraph()
                flushQuote()
                skippingExcerptQuote = false
                continue
            }

            // Extraer URL de "Clipped from: ..." sin mostrarlo en el cuerpo
            if (trimmed.startsWith("Clipped from:", ignoreCase = true)) {
                val urlPart = trimmed.substringAfter(':').trim()
                if (sourceUrl.isNullOrBlank() &&
                    (urlPart.startsWith("http://", true) || urlPart.startsWith("https://", true))
                ) {
                    sourceUrl = urlPart
                }
                continue
            }

            // Omitir sección "## Excerpt" y su bloque de cita inmediatamente posterior
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                flushQuote()
                val level = headingMatch.groupValues[1].length
                val headingText = cleanInlineMarkdown(headingMatch.groupValues[2].trim())
                if (headingText.equals("Excerpt", ignoreCase = true) ||
                    headingText.equals("Extracto", ignoreCase = true)
                ) {
                    skippingExcerptQuote = true
                    continue
                }
                skippingExcerptQuote = false
                if (level == 1 && docTitle == fallbackTitle) {
                    docTitle = headingText
                }
                if (level == 1 && chapterBlockLists.isEmpty()) {
                    startChapter(headingText)
                    chapterBlockLists.last().add(EpubBlock.Heading(level = 1, text = headingText))
                } else if (level <= 2 && chapterBlockLists.isNotEmpty() && currentBlocks().size >= 8) {
                    startChapter(headingText)
                    chapterBlockLists.last().add(EpubBlock.Heading(level = level, text = headingText))
                } else {
                    currentBlocks().add(EpubBlock.Heading(level = level, text = headingText))
                }
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                quoteBuffer.add(trimmed.removePrefix(">").trimStart())
                continue
            }

            skippingExcerptQuote = false
            flushQuote()

            // Imagen en línea independiente (o envuelta en enlace [![alt](img)](link))
            val unwrappedTrimmed = linkedImageRegex.replace(trimmed) { mr ->
                "![${mr.groupValues[1]}](${mr.groupValues[2]})"
            }
            val standaloneImage = imageRegex.matchEntire(unwrappedTrimmed)
            if (standaloneImage != null) {
                flushParagraph()
                val alt = standaloneImage.groupValues[1].trim()
                val imgUrl = extractCleanImageUrl(standaloneImage.groupValues[2])
                if (isRenderableImageUrl(imgUrl)) {
                    currentBlocks().add(EpubBlock.RemoteImage(url = imgUrl, alt = alt))
                }
                continue
            }

            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                flushParagraph()
                val itemText = cleanInlineMarkdown(trimmed.drop(2).trim())
                if (itemText.isNotBlank()) {
                    currentBlocks().add(EpubBlock.Paragraph("• $itemText", isFirstInChapter = false))
                }
                continue
            }

            val olMatch = orderedListRegex.matchEntire(trimmed)
            if (olMatch != null) {
                flushParagraph()
                val num = olMatch.groupValues[1]
                val itemText = cleanInlineMarkdown(olMatch.groupValues[2].trim())
                if (itemText.isNotBlank()) {
                    currentBlocks().add(EpubBlock.Paragraph("$num. $itemText", isFirstInChapter = false))
                }
                continue
            }

            paragraphBuffer.add(trimmed)
        }

        flushParagraph()
        flushQuote()
        if (inCodeBlock) flushCode()

        if (chapterBlockLists.isEmpty()) {
            startChapter(docTitle)
            chapterBlockLists.last().add(EpubBlock.Paragraph("(Relato vacío)", isFirstInChapter = true))
        }

        val chapters = chapterTitles.mapIndexed { idx, title ->
            EpubChapterMeta(index = idx, id = "md_$idx", href = "md_$idx", title = title)
        }
        val toc = chapters.mapIndexed { idx, ref ->
            TocEntry(id = "md_toc_$idx", title = ref.title, href = ref.href, chapterIndex = idx)
        }
        val wordCounts = chapterBlockLists.map { blocks ->
            blocks.sumOf { block ->
                when (block) {
                    is EpubBlock.Heading -> TtsTextProcessor.countWords(block.text)
                    is EpubBlock.Paragraph -> TtsTextProcessor.countWords(block.text)
                    is EpubBlock.Quote -> TtsTextProcessor.countWords(block.text)
                    is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> 0
                }
            }
        }
        val plain = chapterBlockLists.flatten().mapNotNull { block ->
            when (block) {
                is EpubBlock.Heading -> block.text
                is EpubBlock.Paragraph -> block.text
                is EpubBlock.Quote -> block.text
                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
            }
        }.joinToString("\n\n")

        return ParsedMarkdownDocument(
            metadata = EpubBookMetadata(
                title = docTitle,
                author = author.orEmpty(),
                chapters = chapters,
                toc = toc,
            ),
            chaptersBlocks = chapterBlockLists,
            wordCountsPerChapter = wordCounts,
            plainText = plain,
            sourceUrl = sourceUrl,
            author = author,
            excerpt = excerpt,
        )
    }

    fun splitFrontMatter(rawMarkdown: String): Pair<Map<String, String>, String> {
        val normalized = rawMarkdown.replace("\r\n", "\n").trimStart()
        if (!normalized.startsWith("---\n")) return emptyMap<String, String>() to rawMarkdown
        val endIdx = normalized.indexOf("\n---", startIndex = 4)
        if (endIdx < 0) return emptyMap<String, String>() to rawMarkdown
        val yamlBlock = normalized.substring(4, endIdx)
        val map = mutableMapOf<String, String>()
        yamlBlock.lines().forEach { line ->
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val key = line.substring(0, colonIdx).trim().lowercase()
                val value = line.substring(colonIdx + 1).trim().trim('"', '\'')
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        val rest = normalized.substring(endIdx + 4).trimStart('\n', '\r')
        return map to rest
    }

    fun cleanInlineMarkdown(raw: String): String {
        var text = raw
        text = imageRegex.replace(text) { mr -> mr.groupValues[1].trim() }
        text = linkRegex.replace(text) { mr -> mr.groupValues[1].trim() }
        text = inlineCodeRegex.replace(text) { mr -> mr.groupValues[1] }
        repeat(2) {
            text = inlineDecorationRegex.replace(text) { mr -> mr.groupValues[2] }
        }
        return text.trim()
    }

    fun extractTitleOrNull(rawMarkdown: String): String? {
        val (_, body) = splitFrontMatter(rawMarkdown)
        for (line in body.lines()) {
            val trimmed = line.trim()
            val m = headingRegex.matchEntire(trimmed)
            if (m != null) return cleanInlineMarkdown(m.groupValues[2])
        }
        return null
    }

    private fun extractCleanImageUrl(rawTarget: String): String {
        var cleaned = rawTarget.trim()
        if (cleaned.startsWith("<") && cleaned.contains(">")) {
            cleaned = cleaned.substringAfter("<").substringBefore(">").trim()
        } else {
            // Strip optional Markdown title suffix e.g. https://site/img.jpg "title"
            val titleIdx = cleaned.indexOfFirst { it == '"' || it == '\'' }
            if (titleIdx > 0) {
                val beforeQuote = cleaned.substring(0, titleIdx).trim()
                if (beforeQuote.startsWith("http://", true) ||
                    beforeQuote.startsWith("https://", true) ||
                    beforeQuote.startsWith("file://", true)
                ) {
                    cleaned = beforeQuote
                }
            } else if (cleaned.contains(' ')) {
                cleaned = cleaned.substringBefore(' ').trim()
            }
        }
        return cleaned.replace(" ", "%20")
    }

    private fun isRenderableImageUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("file://")
    }
}

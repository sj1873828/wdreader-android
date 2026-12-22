package com.example.data.reader

import androidx.compose.runtime.Immutable
import com.example.data.util.TextSearchUtils
import com.example.di.DispatcherProvider
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

@Immutable
data class TocEntry(
    val id: String,
    val title: String,
    val href: String,
    val chapterIndex: Int,
)

@Immutable
data class ReaderSearchHit(
    val title: String,
    val excerpt: String,
    val chapterIndex: Int,
    val pageNumber: Int,
)

sealed interface EpubBlock {
    data class Heading(val text: String, val level: Int) : EpubBlock
    data class Paragraph(val text: String, val isFirstInChapter: Boolean = false) : EpubBlock
    data class Quote(val text: String) : EpubBlock
    data class ImageAsset(val zipPath: String, val bytes: ByteArray) : EpubBlock {
        override fun equals(other: Any?): Boolean =
            other is ImageAsset && zipPath == other.zipPath
        override fun hashCode(): Int = zipPath.hashCode()
    }
    data class RemoteImage(val url: String, val alt: String = "") : EpubBlock
}

@Immutable
data class EpubChapterMeta(
    val index: Int,
    val id: String,
    val href: String,
    val title: String,
)

@Immutable
data class EpubBookMetadata(
    val title: String,
    val author: String,
    val chapters: List<EpubChapterMeta>,
    val toc: List<TocEntry>,
)

class EpubEngine(
    private val file: File,
    private val dispatchers: DispatcherProvider,
) {
    private var rootDir: String = ""
    private var metadata: EpubBookMetadata? = null

    suspend fun loadMetadata(): EpubBookMetadata = withContext(dispatchers.io) {
        metadata?.let { return@withContext it }

        ZipFile(file).use { zip ->
            val containerEntry = zip.getEntry("META-INF/container.xml")
                ?: error("EPUB inválido: falta META-INF/container.xml")
            val containerXml = zip.getInputStream(containerEntry).bufferedReader().readText()
            val containerDoc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val rootPath = containerDoc.selectFirst("rootfile")?.attr("full-path")
                ?: error("EPUB inválido: no se encontró rootfile")
            rootDir = rootPath.substringBeforeLast('/', "")

            val opfEntry = zip.getEntry(rootPath)
                ?: error("EPUB inválido: no se encontró $rootPath")
            val opfXml = zip.getInputStream(opfEntry).bufferedReader().readText()
            val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())

            val title = opfDoc.selectFirst("dc|title, title")?.text()?.trim()
                ?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            val author = opfDoc.selectFirst("dc|creator, creator")?.text()?.trim().orEmpty()

            val manifestById = mutableMapOf<String, Pair<String, String>>()
            opfDoc.select("manifest > item").forEach { item ->
                val id = item.attr("id")
                val href = decodeHref(item.attr("href"))
                val mediaType = item.attr("media-type")
                val props = item.attr("properties")
                if (id.isNotBlank() && href.isNotBlank()) {
                    manifestById[id] = href to (if (props.contains("nav")) "nav" else mediaType)
                }
            }

            val spineItems = opfDoc.select("spine > itemref").mapNotNull { ref ->
                val idref = ref.attr("idref")
                val pair = manifestById[idref] ?: return@mapNotNull null
                Triple(idref, resolvePath(rootDir, pair.first), pair.second)
            }

            // Extraer TOC desde nav (EPUB3) o ncx (EPUB2)
            val navPath = manifestById.values.firstOrNull { it.second == "nav" }?.first
            val ncxId = opfDoc.selectFirst("spine")?.attr("toc")
            val ncxPath = ncxId?.let { manifestById[it]?.first }
                ?: manifestById.values.firstOrNull { it.second.contains("ncx", ignoreCase = true) }?.first

            val rawToc = when {
                navPath != null -> parseNavToc(zip, resolvePath(rootDir, navPath))
                ncxPath != null -> parseNcxToc(zip, resolvePath(rootDir, ncxPath))
                else -> emptyList()
            }

            val tocByPath = rawToc.associateBy { it.second.substringBefore('#') }
            val chapters = spineItems.mapIndexed { idx, (id, path, _) ->
                val tocTitle = tocByPath[path]?.first
                EpubChapterMeta(
                    index = idx,
                    id = id,
                    href = path,
                    title = tocTitle ?: "Capítulo ${idx + 1}",
                )
            }

            val tocEntries = if (rawToc.isNotEmpty()) {
                rawToc.mapIndexed { idx, (label, href) ->
                    val cleanHref = href.substringBefore('#')
                    val chIndex = chapters.indexOfFirst { it.href == cleanHref }.coerceAtLeast(0)
                    TocEntry(
                        id = "toc_$idx",
                        title = label,
                        href = href,
                        chapterIndex = chIndex,
                    )
                }
            } else {
                chapters.map {
                    TocEntry(
                        id = it.id,
                        title = it.title,
                        href = it.href,
                        chapterIndex = it.index,
                    )
                }
            }

            EpubBookMetadata(
                title = title,
                author = author,
                chapters = chapters,
                toc = tocEntries,
            ).also { metadata = it }
        }
    }

    suspend fun loadChapterBlocks(chapterIndex: Int): List<EpubBlock> = withContext(dispatchers.io) {
        val meta = loadMetadata()
        val chapter = meta.chapters.getOrNull(chapterIndex) ?: return@withContext emptyList()
        val chapterDir = chapter.href.substringBeforeLast('/', "")

        ZipFile(file).use { zip ->
            val entry = findZipEntry(zip, chapter.href) ?: return@withContext emptyList()
            val html = zip.getInputStream(entry).bufferedReader().readText()
            val doc = Jsoup.parse(html)
            val blocks = mutableListOf<EpubBlock>()
            var firstParagraphMarked = false

            val body = doc.body()
            val elements = body.select("h1, h2, h3, h4, p, blockquote, li, img, svg image")
            if (elements.isEmpty()) {
                val fallbackText = body.text().trim()
                if (fallbackText.isNotEmpty()) {
                    blocks.add(EpubBlock.Paragraph(fallbackText, isFirstInChapter = true))
                }
                return@withContext blocks
            }

            for (el in elements) {
                if (isNestedInsideParagraph(el)) continue
                when (el.tagName().lowercase()) {
                    "h1", "h2", "h3", "h4" -> {
                        val t = el.text().trim()
                        if (t.isNotEmpty()) {
                            val level = el.tagName().drop(1).toIntOrNull() ?: 2
                            blocks.add(EpubBlock.Heading(t, level))
                        }
                    }
                    "blockquote" -> {
                        val t = el.text().trim()
                        if (t.isNotEmpty()) blocks.add(EpubBlock.Quote(t))
                    }
                    "img", "image" -> {
                        val src = el.attr("src").ifBlank { el.attr("xlink:href") }.ifBlank { el.attr("href") }
                        if (src.isNotBlank()) {
                            val imgPath = resolvePath(chapterDir, decodeHref(src))
                            findZipEntry(zip, imgPath)?.let { imgEntry ->
                                val bytes = zip.getInputStream(imgEntry).readBytes()
                                if (bytes.isNotEmpty()) {
                                    blocks.add(EpubBlock.ImageAsset(imgPath, bytes))
                                }
                            }
                        }
                    }
                    "p", "li" -> {
                        // Extraer imagen incrustada dentro del párrafo si existe
                        el.selectFirst("img")?.let { imgEl ->
                            val src = imgEl.attr("src")
                            if (src.isNotBlank()) {
                                val imgPath = resolvePath(chapterDir, decodeHref(src))
                                findZipEntry(zip, imgPath)?.let { imgEntry ->
                                    val bytes = zip.getInputStream(imgEntry).readBytes()
                                    if (bytes.isNotEmpty()) {
                                        blocks.add(EpubBlock.ImageAsset(imgPath, bytes))
                                    }
                                }
                            }
                        }
                        val t = el.text().trim()
                        if (t.isNotEmpty()) {
                            val prefix = if (el.tagName().equals("li", true)) "• " else ""
                            blocks.add(
                                EpubBlock.Paragraph(
                                    text = prefix + t,
                                    isFirstInChapter = !firstParagraphMarked,
                                ),
                            )
                            firstParagraphMarked = true
                        }
                    }
                }
            }
            blocks
        }
    }

    suspend fun extractChaptersPlainText(chapterIndices: List<Int>): String =
        withContext(dispatchers.io) {
            val meta = loadMetadata()
            ZipFile(file).use { zip ->
                chapterIndices.distinct().sorted().mapNotNull { idx ->
                    val chapter = meta.chapters.getOrNull(idx) ?: return@mapNotNull null
                    val entry = findZipEntry(zip, chapter.href) ?: return@mapNotNull null
                    val html = zip.getInputStream(entry).bufferedReader().readText()
                    val doc = Jsoup.parse(html)
                    val text = doc.select("h1, h2, h3, h4, p, blockquote, li")
                        .joinToString("\n\n") { it.text().trim() }
                        .ifBlank { doc.body().text().trim() }
                    "${chapter.title}\n\n$text"
                }.joinToString("\n\n---\n\n")
            }
        }

    suspend fun getWordCountsPerChapter(): List<Int> = withContext(dispatchers.io) {
        val meta = loadMetadata()
        ZipFile(file).use { zip ->
            meta.chapters.map { chapter ->
                val entry = findZipEntry(zip, chapter.href) ?: return@map 0
                val html = zip.getInputStream(entry).bufferedReader().readText()
                val text = Jsoup.parse(html).body().text()
                com.example.data.tts.TtsTextProcessor.countWords(text)
            }
        }
    }

    suspend fun search(query: String): List<ReaderSearchHit> = withContext(dispatchers.io) {
        if (query.isBlank()) return@withContext emptyList()
        val meta = loadMetadata()
        val hits = mutableListOf<ReaderSearchHit>()
        ZipFile(file).use { zip ->
            for (chapter in meta.chapters) {
                if (hits.size >= 40) break
                val entry = findZipEntry(zip, chapter.href) ?: continue
                val html = zip.getInputStream(entry).bufferedReader().readText()
                val text = Jsoup.parse(html).body().text()
                val excerpt = TextSearchUtils.findExcerpt(text, query)
                if (excerpt != null) {
                    hits.add(
                        ReaderSearchHit(
                            title = chapter.title,
                            excerpt = "...$excerpt...",
                            chapterIndex = chapter.index,
                            pageNumber = 0,
                        ),
                    )
                }
            }
        }
        hits
    }

    private fun parseNavToc(zip: ZipFile, navPath: String): List<Pair<String, String>> {
        val entry = findZipEntry(zip, navPath) ?: return emptyList()
        val navDir = navPath.substringBeforeLast('/', "")
        val html = zip.getInputStream(entry).bufferedReader().readText()
        val doc = Jsoup.parse(html)
        val nav = doc.selectFirst("nav[epub|type=toc], nav[role=doc-toc], nav") ?: return emptyList()
        return nav.select("a[href]").mapNotNull { a ->
            val label = a.text().trim()
            val href = decodeHref(a.attr("href"))
            if (label.isNotBlank() && href.isNotBlank()) {
                label to resolvePath(navDir, href)
            } else {
                null
            }
        }
    }

    private fun parseNcxToc(zip: ZipFile, ncxPath: String): List<Pair<String, String>> {
        val entry = findZipEntry(zip, ncxPath) ?: return emptyList()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val xml = zip.getInputStream(entry).bufferedReader().readText()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        return doc.select("navPoint").mapNotNull { point ->
            val label = point.selectFirst("navLabel > text")?.text()?.trim().orEmpty()
            val src = decodeHref(point.selectFirst("content")?.attr("src").orEmpty())
            if (label.isNotBlank() && src.isNotBlank()) {
                label to resolvePath(ncxDir, src)
            } else {
                null
            }
        }
    }

    private fun isNestedInsideParagraph(el: Element): Boolean {
        val parentTag = el.parent()?.tagName()?.lowercase() ?: return false
        return (el.tagName().equals("img", true)) && (parentTag == "p" || parentTag == "li")
    }

    private fun findZipEntry(zip: ZipFile, path: String) =
        zip.getEntry(path) ?: zip.entries().asSequence().firstOrNull {
            it.name.equals(path, ignoreCase = true)
        }

    private fun decodeHref(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    private fun resolvePath(baseDir: String, relative: String): String {
        val clean = relative.substringBefore('#')
        val hash = if (relative.contains('#')) "#" + relative.substringAfter('#') else ""
        val combined = if (baseDir.isBlank()) clean else "$baseDir/$clean"
        val parts = mutableListOf<String>()
        combined.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/") + hash
    }
}

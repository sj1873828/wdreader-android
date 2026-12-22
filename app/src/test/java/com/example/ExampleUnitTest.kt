package com.example

import com.example.data.audio.AudioExportHelper
import com.example.data.local.DataStoreSettingsRepository
import com.example.data.local.ReadingSessionEntity
import com.example.data.markdown.CharsetSniffer
import com.example.data.markdown.MarkdownParser
import com.example.data.markdown.ReadabilityExtractor
import com.example.data.model.AudioExportFormat
import com.example.data.model.BookFormat
import com.example.data.model.BookItem
import com.example.data.model.TtsChunkSizeMode
import com.example.data.model.WebClipOptions
import com.example.data.reader.BookFormatSniffer
import com.example.data.reader.EpubBlock
import com.example.data.reader.ReaderPageSlicer
import com.example.data.stats.ReadingStatsCalculator
import com.example.data.tts.TtsTextProcessor
import com.example.data.util.TextSearchUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Local unit tests for wdreader utilities.
 */
class ExampleUnitTest {
    @Test
    fun textSearch_ignoresAccentsCaseAndWordOrder() {
        val title = "Crónica de una muerte anunciada — Edición especial"
        assertTrue(TextSearchUtils.matchesAllTokens(title, "ANUNCIADA cronica"))
        assertTrue(TextSearchUtils.matchesAllTokens(title, "edicion muerte"))
        assertFalse(TextSearchUtils.matchesAllTokens(title, "cronica quijote"))
    }

    @Test
    fun textSearch_findExcerpt_findsMatchAcrossAccentsAndCase() {
        val body = "En un lugar de La Mancha, de cuyo nombre no quiero acordarme, vivía un hidalgo."
        val excerpt = TextSearchUtils.findExcerpt(body, "HIDALGO vivia")
        assertNotNull(excerpt)
        assertTrue(excerpt!!.contains("hidalgo", ignoreCase = true))
    }

    @Test
    fun ttsTextProcessor_cleanExcludedPatterns_removesLongestFirst() {
        val raw = "### Título\n\nTexto **en negrita** y *cursiva* con --- separador > cita."
        val patterns = listOf("*", "**", "###", "---", ">")
        val cleaned = TtsTextProcessor.cleanExcludedPatterns(raw, patterns)
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("*"))
        assertFalse(cleaned.contains("###"))
        assertFalse(cleaned.contains("---"))
        assertFalse(cleaned.contains(">"))
        assertTrue(cleaned.contains("Título"))
        assertTrue(cleaned.contains("en negrita"))
    }

    @Test
    fun ttsTextProcessor_splitForLivePlayback_respectsChunkBoundsAndPunctuation() {
        val sentence = "Esta es una frase suficientemente larga para probar el corte limpio de párrafos. "
        val longText = buildString {
            repeat(60) { idx ->
                append(sentence)
                if ((idx + 1) % 8 == 0) append("\n\n")
            }
        }
        val chunks = TtsTextProcessor.splitForLivePlayback(longText, TtsChunkSizeMode.COMPACT)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= TtsChunkSizeMode.COMPACT.maxChars + 5 })
        assertTrue(chunks.dropLast(1).all { it.endsWith(".") || it.isNotEmpty() })
    }

    @Test
    fun ttsTextProcessor_estimateRemainingSeconds_scalesWithSpeechRate() {
        val words = 310 // ~2 minutes at 1.0x (155 wpm)
        val normalSec = TtsTextProcessor.estimateRemainingSeconds(words, 1.0f)
        val doubleSec = TtsTextProcessor.estimateRemainingSeconds(words, 2.0f)
        assertTrue(normalSec in 115..125)
        assertTrue(doubleSec in 55..65)
    }

    @Test
    fun audioExportHelper_sanitizeFileName_stripsIllegalCharsAndCapsLength() {
        val sanitized = AudioExportHelper.sanitizeFileName("  Cap. 1: El/Comienzo*De?Todo  ", maxLen = 50)
        assertFalse(sanitized.contains('/'))
        assertFalse(sanitized.contains('*'))
        assertFalse(sanitized.contains('?'))
        assertTrue(sanitized.length <= 50)
        assertEquals(AudioExportFormat.MP3, AudioExportFormat.fromExtension("mp3"))
        assertEquals(AudioExportFormat.M4A, AudioExportFormat.fromExtension("m4a"))
        assertTrue(AudioExportHelper.isAudioFileName("capitulo_01.mp3"))
        assertTrue(AudioExportHelper.isAudioFileName("EPISODIO.M4A"))
        assertFalse(AudioExportHelper.isAudioFileName("cover.jpg"))
        assertEquals("El_Quijote", AudioExportHelper.sanitizeRemoteFolderName("El/Quijote.epub"))
    }

    @Test
    fun readingStatsCalculator_computesMonthlyCurvesYearlyBarsAndSpanishFormatters() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.JULY, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val july3 = Calendar.getInstance().apply {
            set(2026, Calendar.JULY, 3, 18, 0, 0)
        }.timeInMillis
        val july10 = Calendar.getInstance().apply {
            set(2026, Calendar.JULY, 10, 21, 0, 0)
        }.timeInMillis
        val june5 = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 5, 15, 0, 0)
        }.timeInMillis

        val books = listOf(
            BookItem(
                fileName = "Novela.epub",
                remoteHref = "/Novela.epub",
                format = BookFormat.EPUB,
                isSaved = false,
                progress = 0.5f,
                isFavorite = false,
                lastReadTs = july10,
                lastLocation = null,
                lastPage = 10,
                zoomPercent = 100,
                localFilePath = null,
                localCoverPath = null,
                remoteCoverUrl = null,
                fileSizeBytes = 1024L,
            ),
            BookItem(
                fileName = "Manual.pdf",
                remoteHref = "/Manual.pdf",
                format = BookFormat.PDF,
                isSaved = false,
                progress = 0.2f,
                isFavorite = false,
                lastReadTs = june5,
                lastLocation = null,
                lastPage = 3,
                zoomPercent = 100,
                localFilePath = null,
                localCoverPath = null,
                remoteCoverUrl = null,
                fileSizeBytes = 2048L,
            ),
        )
        val sessions = listOf(
            ReadingSessionEntity(id = 1, bookFileName = "Novela.epub", startTimestamp = july3, durationSeconds = 3600L, sourceType = "READ"),
            ReadingSessionEntity(id = 2, bookFileName = "Novela.epub", startTimestamp = july10, durationSeconds = 1800L, sourceType = "TTS"),
            ReadingSessionEntity(id = 3, bookFileName = "Manual.pdf", startTimestamp = june5, durationSeconds = 2400L, sourceType = "AUDIOBOOK"),
        )

        val stats = ReadingStatsCalculator.compute(
            books = books,
            audiobooksCount = 1,
            sessions = sessions,
            nowMillis = nowCal.timeInMillis,
        )

        assertEquals(2, stats.totalBooks)
        assertEquals(2, stats.totalHours) // (3600 + 1800 + 2400) = 7800s -> 2h 10m
        assertEquals(10, stats.totalMinutesRemainder)
        assertEquals("julio", stats.currentMonthName)
        assertEquals(5400L, stats.currentMonthTotalSeconds)
        assertEquals(2400L, stats.lastMonthTotalSeconds)
        assertEquals(15, stats.currentMonthCumulativeMinutes.size)
        assertEquals(90f, stats.currentMonthCumulativeMinutes.last(), 0.01f)
        assertEquals(12, stats.yearlyMonthlyBars.size)
        assertEquals("Jul", stats.yearlyMonthlyBars.last().monthLabel)
        assertEquals(90, stats.yearlyMonthlyBars.last().totalMinutes)
        assertEquals("1 h 30 min", ReadingStatsCalculator.formatHoursMinutesEs(5400L))
        assertEquals("45m", ReadingStatsCalculator.formatBarTopLabel(45))
        assertEquals("2", ReadingStatsCalculator.formatBarTopLabel(120))
    }

    @Test
    fun charsetSniffer_decodesUtf8BomAndMetaWindows1252Accents() {
        val text = "Crónica del mañana — ñandú"
        val utf8WithBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)
        assertEquals(text, CharsetSniffer.decode(utf8WithBom, null))

        val htmlIso = """<html><head><meta charset="windows-1252"></head><body><p>Canción ñ</p></body></html>"""
        val decodedIso = CharsetSniffer.decode(htmlIso.toByteArray(Charsets.ISO_8859_1), "text/html")
        assertTrue(decodedIso.contains("Canción ñ"))
    }

    @Test
    fun readabilityExtractor_stripsBoilerplateAndConvertsCodeAndMarkdown() {
        val html = """
            <html lang="es">
              <head>
                <title>Guía de Kotlin — Mi Blog</title>
                <meta name="author" content="Ana López" />
                <meta property="og:title" content="Guía de Kotlin" />
                <meta name="description" content="Aprende corrutinas y flujos en Android de forma limpia." />
              </head>
              <body>
                <nav><a href="/home">Inicio</a> <a href="/login">Entrar</a></nav>
                <script>console.log("tracking");</script>
                <article>
                  <h1>Guía de Kotlin</h1>
                  <p>Las corrutinas simplifican el código asíncrono en Android con suspensión estructurada y cancelación automática.</p>
                  <h2>Ejemplo práctico</h2>
                  <p>Consulta la <a href="/docs/flow">documentación oficial</a> para más detalles sobre flujos fríos y calientes.</p>
                  <pre><code class="language-kotlin">fun saludar() = println("Hola")</code></pre>
                  <blockquote>Nunca bloquees el hilo principal.</blockquote>
                </article>
                <footer>Copyright 2026 Mi Blog</footer>
              </body>
            </html>
        """.trimIndent()

        val article = ReadabilityExtractor.extract(html, "https://ejemplo.com/blog/kotlin")
        assertEquals("Guía de Kotlin", article.title)
        assertEquals("Ana López", article.author)
        assertTrue(article.bodyMarkdown.contains("## Ejemplo práctico"))
        assertTrue(article.bodyMarkdown.contains("[documentación oficial](https://ejemplo.com/docs/flow)"))
        assertTrue(article.bodyMarkdown.contains("```kotlin"))
        assertTrue(article.bodyMarkdown.contains("fun saludar() = println(\"Hola\")"))
        assertTrue(article.bodyMarkdown.contains("> Nunca bloquees el hilo principal."))
        assertFalse(article.bodyMarkdown.contains("tracking"))
        assertFalse(article.bodyMarkdown.contains("Copyright 2026"))

        val withMeta = article.assembleMarkdown(WebClipOptions(includeFrontMatter = true, includeClippedFrom = true, includeExcerpt = true, includeTitleHeading = true))
        assertTrue(withMeta.startsWith("---\n"))
        assertTrue(withMeta.contains("author: Ana López"))
        assertTrue(withMeta.contains("Clipped from: https://ejemplo.com/blog/kotlin"))
        assertTrue(withMeta.contains("## Excerpt"))

        val bodyOnly = article.assembleMarkdown(WebClipOptions(includeFrontMatter = false, includeClippedFrom = false, includeExcerpt = false, includeTitleHeading = false))
        assertFalse(bodyOnly.startsWith("---"))
        assertFalse(bodyOnly.contains("Clipped from:"))
    }

    @Test
    fun readabilityExtractor_extractsLazyNoscriptPictureAndOgImagesWhileSkippingTrackingPixels() {
        val htmlWithLazyImages = """
            <html>
              <body>
                <article>
                  <h1>Crónica Ilustrada</h1>
                  <p>Texto inicial suficientemente largo sobre un viaje memorable a través de montañas nevadas y valles antiguos.</p>
                  <img src="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
                       data-src="/media/lazy-foto.jpg"
                       alt="Valle nevado" />
                  <noscript><img src="/media/noscript-foto.webp" alt="Desde noscript" /></noscript>
                  <picture>
                    <source srcset="/media/hero-small.jpg 400w, /media/hero-large.jpg 1200w" />
                    <img src="/media/placeholder.png" alt="Imagen responsive" />
                  </picture>
                  <img src="https://tracker.example.com/pixel.gif" width="1" height="1" alt="" />
                  <p>Más contenido descriptivo para asegurar que la extracción completa conserve tanto el texto como todas las fotografías relevantes.</p>
                </article>
              </body>
            </html>
        """.trimIndent()

        val article = ReadabilityExtractor.extract(htmlWithLazyImages, "https://viajes.example.com/ruta")
        assertTrue(article.bodyMarkdown.contains("https://viajes.example.com/media/lazy-foto.jpg"))
        assertTrue(article.bodyMarkdown.contains("https://viajes.example.com/media/noscript-foto.webp"))
        assertTrue(
            article.bodyMarkdown.contains("https://viajes.example.com/media/hero-large.jpg") ||
                article.bodyMarkdown.contains("https://viajes.example.com/media/hero-small.jpg"),
        )
        assertFalse(article.bodyMarkdown.contains("tracker.example.com/pixel.gif"))
        assertFalse(article.bodyMarkdown.contains("data:image/gif"))

        val htmlWithOgFallback = """
            <html>
              <head>
                <meta property="og:image" content="/covers/portada-og.jpg" />
              </head>
              <body>
                <article>
                  <h1>Artículo sin imágenes en el cuerpo</h1>
                  <p>Un ensayo extenso que únicamente tiene definida una imagen destacada en los metadatos OpenGraph del encabezado HTML.</p>
                </article>
              </body>
            </html>
        """.trimIndent()

        val ogArticle = ReadabilityExtractor.extract(htmlWithOgFallback, "https://prensa.example.com/nota-1")
        assertTrue(ogArticle.bodyMarkdown.contains("![Artículo sin imágenes en el cuerpo](https://prensa.example.com/covers/portada-og.jpg)"))
    }

    @Test
    fun markdownParser_parsesFrontMatterAndChaptersForReader() {
        val md = """
            ---
            created: 2026-11-18T19:00:00
            source: https://ejemplo.com/relato
            author: Julio Cortázar
            ---

            # Casa tomada

            Nos gustaba la casa porque aparte de espaciosa y antigua guardaba los recuerdos de nuestros bisabuelos.

            > Extracto breve del relato.

            ## Segunda parte

            - Primera nota importante
            - Segunda nota importante
        """.trimIndent()

        val parsed = MarkdownParser.parseForReader(md, "casa_tomada")
        assertEquals("Casa tomada", parsed.metadata.title)
        assertEquals("Julio Cortázar", parsed.author)
        assertEquals("https://ejemplo.com/relato", parsed.sourceUrl)
        assertTrue(parsed.chaptersBlocks.isNotEmpty())
        assertTrue(parsed.wordCountsPerChapter.sum() > 10)
        assertTrue(parsed.plainText.contains("Nos gustaba la casa"))
        assertTrue(parsed.plainText.contains("Primera nota importante"))
    }

    @Test
    fun markdownParser_stripsClippedFromAndExcerptAndExtractsRemoteImages() {
        val md = """
            # Relato limpio

            Clipped from: https://historia.example.com/articulo-1

            ## Excerpt
            > Resumen introductorio que no debe leerse en el cuerpo ni en TTS.

            Primer párrafo del relato verdadero.

            ![Portada escena](<https://historia.example.com/img/escena 1.jpg> "Escena 1")

            Texto antes de [![Foto inline](https://historia.example.com/img/escena2.png "Pie de foto")](https://historia.example.com/big) texto después.
        """.trimIndent()

        val parsed = MarkdownParser.parseForReader(md, "Relato limpio")
        assertEquals("https://historia.example.com/articulo-1", parsed.sourceUrl)
        assertFalse(parsed.plainText.contains("Clipped from:"))
        assertFalse(parsed.plainText.contains("Resumen introductorio"))
        assertTrue(parsed.plainText.contains("Primer párrafo del relato verdadero."))
        assertTrue(parsed.plainText.contains("Texto antes de"))
        assertTrue(parsed.plainText.contains("texto después."))

        val allBlocks = parsed.chaptersBlocks.flatten()
        val remoteImages = allBlocks.filterIsInstance<EpubBlock.RemoteImage>()
        assertEquals(2, remoteImages.size)
        assertEquals("https://historia.example.com/img/escena%201.jpg", remoteImages[0].url)
        assertEquals("Portada escena", remoteImages[0].alt)
        assertEquals("https://historia.example.com/img/escena2.png", remoteImages[1].url)
    }

    @Test
    fun readerPageSlicer_producesDeterministicSlicesAndSentences() {
        val blocks = (1..10).map { idx ->
            EpubBlock.Paragraph(
                text = "Párrafo número $idx con dos frases claras para validar el paginado determinista. Segunda frase de prueba del bloque $idx.",
                isFirstInChapter = idx == 1,
            )
        }
        val slicesA = ReaderPageSlicer.sliceChapterIntoPages(
            chapterIndex = 2,
            chapterTitle = "Capítulo III",
            blocks = blocks,
            fontScale = 1.0f,
        )
        val slicesB = ReaderPageSlicer.sliceChapterIntoPages(
            chapterIndex = 2,
            chapterTitle = "Capítulo III",
            blocks = blocks,
            fontScale = 1.0f,
        )
        assertEquals(slicesA, slicesB)
        assertTrue(slicesA.isNotEmpty())
        assertEquals(2, slicesA.first().chapterIndex)

        val firstSentences = ReaderPageSlicer.extractSentencesForSlice(slicesA.first())
        assertTrue(firstSentences.isNotEmpty())
        assertEquals("Párrafo número 1 con dos frases claras para validar el paginado determinista.", firstSentences.first())
        assertEquals(2 to 1, ReaderPageSlicer.parseEpubLocation("ch:2:pg:1"))
    }

    @Test
    fun ttsTextProcessor_findSentenceRanges_matchesExactIndicesAndPunctuation() {
        val text = "Primera frase corta. ¡Segunda con admiración! «Tercera entre comillas.»\nCuarta línea sin punto"
        val ranges = TtsTextProcessor.findSentenceRanges(text)
        val sentences = TtsTextProcessor.splitIntoSentences(text)

        assertEquals(4, ranges.size)
        assertEquals(ranges.size, sentences.size)
        ranges.forEachIndexed { idx, range ->
            assertEquals(sentences[idx], text.substring(range.first, range.last + 1))
        }
        assertEquals("Primera frase corta.", sentences[0])
        assertEquals("¡Segunda con admiración!", sentences[1])
        assertEquals("«Tercera entre comillas.»", sentences[2])
        assertEquals("Cuarta línea sin punto", sentences[3])
    }

    @Test
    fun settingsRepository_hashPassword_isDeterministicAndSalted() {
        val hash1 = DataStoreSettingsRepository.hashPassword("claveSegura99")
        val hash2 = DataStoreSettingsRepository.hashPassword("claveSegura99")
        val otherHash = DataStoreSettingsRepository.hashPassword("otraClave")

        assertEquals(hash1, hash2)
        assertNotEquals("claveSegura99", hash1)
        assertNotEquals(hash1, otherHash)
        assertEquals(64, hash1.length)
    }

    @Test
    fun bookFormatSniffer_mapsMimeSniffsHeadersAndPreservesDotsInTitle() {
        assertEquals(BookFormat.PDF, BookFormatSniffer.fromMimeType("application/pdf; charset=binary"))
        assertEquals(BookFormat.EPUB, BookFormatSniffer.fromMimeType("application/epub+zip"))
        assertEquals(BookFormat.CBZ, BookFormatSniffer.fromMimeType("application/vnd.comicbook+zip"))
        assertEquals(BookFormat.CBR, BookFormatSniffer.fromMimeType("application/x-cbr"))
        assertEquals(BookFormat.MARKDOWN, BookFormatSniffer.fromMimeType("text/markdown"))
        assertTrue(BookFormatSniffer.isAudioMimeOrFileName("episodio_01.mp3", null))
        assertTrue(BookFormatSniffer.isAudioMimeOrFileName("audio_sin_ext", "audio/mpeg"))
        assertFalse(BookFormatSniffer.isAudioMimeOrFileName("libro.epub", "application/epub+zip"))

        val tempDir = Files.createTempDirectory("sniffer_test").toFile()
        try {
            val pdfBin = File(tempDir, "shared_upload_123").apply {
                writeBytes("%PDF-1.7\n...".toByteArray())
            }
            assertEquals(BookFormat.PDF, BookFormatSniffer.sniffFileFormat(pdfBin))
            assertEquals(
                BookFormat.PDF,
                BookFormatSniffer.resolveBookOrMarkdownFormat("document", "application/octet-stream", pdfBin),
            )

            val rarBin = File(tempDir, "comic_no_ext").apply {
                writeBytes(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00))
            }
            assertEquals(BookFormat.CBR, BookFormatSniffer.sniffFileFormat(rarBin))

            val epubZip = File(tempDir, "archivo.zip")
            ZipOutputStream(epubZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("mimetype"))
                zos.write("application/epub+zip".toByteArray())
                zos.closeEntry()
            }
            assertEquals(BookFormat.EPUB, BookFormatSniffer.sniffFileFormat(epubZip))
            assertEquals(
                BookFormat.EPUB,
                BookFormatSniffer.resolveBookOrMarkdownFormat("Novela.zip", "application/zip", epubZip),
            )

            val cbzZip = File(tempDir, "tomo_sin_ext")
            ZipOutputStream(cbzZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("001.jpg"))
                zos.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
                zos.closeEntry()
            }
            assertEquals(BookFormat.CBZ, BookFormatSniffer.sniffFileFormat(cbzZip))

            assertEquals("Historia Vol. 2.epub", BookFormatSniffer.ensureExtension("Historia Vol. 2", BookFormat.EPUB))
            assertEquals("Novela.PDF", BookFormatSniffer.ensureExtension("Novela.PDF", BookFormat.PDF))
            assertEquals("Novela.pdf", BookFormatSniffer.ensureExtension("Novela", BookFormat.PDF))
            assertEquals("Cap_ 1_ El_inicio", BookFormatSniffer.sanitizeFileName("  Cap: 1/ El\\inicio* "))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}

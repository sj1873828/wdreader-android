package com.example.data.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.util.TextSearchUtils
import com.example.di.DispatcherProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

class PdfEngine(
    private val context: Context,
    private val file: File,
    private val dispatchers: DispatcherProvider,
) : Closeable {

    private val renderMutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var pdfBoxInitialized = false

    suspend fun getPageCount(): Int = withContext(dispatchers.io) {
        ensureOpen().pageCount
    }

    suspend fun renderPage(pageIndex: Int, scaleFactor: Float): Bitmap =
        withContext(dispatchers.io) {
            renderMutex.withLock {
                val r = ensureOpen()
                val safeIndex = pageIndex.coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
                r.openPage(safeIndex).use { page ->
                    val baseWidth = 1080
                    val targetWidth = (baseWidth * scaleFactor.coerceIn(0.6f, 2.5f)).toInt()
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val targetHeight = (targetWidth * aspect).toInt().coerceAtLeast(1)

                    val bitmap = Bitmap.createBitmap(
                        targetWidth,
                        targetHeight,
                        Bitmap.Config.ARGB_8888,
                    )
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    suspend fun extractPageText(pageIndex: Int): String = withContext(dispatchers.io) {
        ensurePdfBox()
        PDDocument.load(file).use { doc ->
            val stripper = PDFTextStripper().apply {
                val pageNum = (pageIndex + 1).coerceIn(1, doc.numberOfPages)
                startPage = pageNum
                endPage = pageNum
            }
            stripper.getText(doc).trim()
        }
    }

    suspend fun extractAllText(): String = withContext(dispatchers.io) {
        ensurePdfBox()
        PDDocument.load(file).use { doc ->
            PDFTextStripper().getText(doc).trim()
        }
    }

    suspend fun getWordCountsPerPage(): List<Int> = withContext(dispatchers.io) {
        ensurePdfBox()
        PDDocument.load(file).use { doc ->
            val stripper = PDFTextStripper()
            val total = doc.numberOfPages
            (1..total).map { p ->
                stripper.startPage = p
                stripper.endPage = p
                val text = stripper.getText(doc)
                com.example.data.tts.TtsTextProcessor.countWords(text)
            }
        }
    }

    suspend fun search(query: String): List<ReaderSearchHit> = withContext(dispatchers.io) {
        if (query.isBlank()) return@withContext emptyList()
        ensurePdfBox()
        val hits = mutableListOf<ReaderSearchHit>()
        PDDocument.load(file).use { doc ->
            val stripper = PDFTextStripper()
            val total = doc.numberOfPages
            for (p in 1..total) {
                if (hits.size >= 25) break
                stripper.startPage = p
                stripper.endPage = p
                val text = stripper.getText(doc)
                val excerpt = TextSearchUtils.findExcerpt(text, query)
                if (excerpt != null) {
                    hits.add(
                        ReaderSearchHit(
                            title = "Página $p",
                            excerpt = "...$excerpt...",
                            chapterIndex = 0,
                            pageNumber = p - 1,
                        ),
                    )
                }
            }
        }
        hits
    }

    private fun ensureOpen(): PdfRenderer {
        renderer?.let { return it }
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        descriptor = pfd
        return PdfRenderer(pfd).also { renderer = it }
    }

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfBoxInitialized = true
        }
    }

    override fun close() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
        descriptor = null
    }
}

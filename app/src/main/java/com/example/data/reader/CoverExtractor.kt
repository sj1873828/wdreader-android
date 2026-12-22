package com.example.data.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.BookFormat
import com.github.junrar.Archive
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

class CoverExtractor {

    fun extractCoverToJpeg(bookFile: File, format: BookFormat, outputCoverFile: File): ByteArray? {
        val bytes = when (format) {
            BookFormat.PDF -> extractPdfCover(bookFile)
            BookFormat.EPUB -> extractEpubCover(bookFile)
            BookFormat.CBZ -> extractCbzCover(bookFile)
            BookFormat.CBR -> extractCbrCover(bookFile)
            BookFormat.MARKDOWN, BookFormat.UNKNOWN -> null
        } ?: return null

        outputCoverFile.parentFile?.mkdirs()
        outputCoverFile.writeBytes(bytes)
        return bytes
    }

    private fun extractPdfCover(file: File): ByteArray? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val targetWidth = 420
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetHeight = (targetWidth * ratio).toInt().coerceIn(200, 900)
                        val bitmap = Bitmap.createBitmap(
                            targetWidth,
                            targetHeight,
                            Bitmap.Config.ARGB_8888,
                        )
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        compressBitmap(bitmap).also { bitmap.recycle() }
                    }
                }
            }
        }.getOrNull()
    }

    private fun extractEpubCover(file: File): ByteArray? {
        return runCatching {
            ZipFile(file).use { zip ->
                val containerEntry = zip.getEntry("META-INF/container.xml") ?: return null
                val containerXml = zip.getInputStream(containerEntry).bufferedReader().readText()
                val containerDoc = Jsoup.parse(containerXml, "", Parser.xmlParser())
                val rootPath = containerDoc.selectFirst("rootfile")?.attr("full-path") ?: return null
                val opfEntry = zip.getEntry(rootPath) ?: return null
                val opfXml = zip.getInputStream(opfEntry).bufferedReader().readText()
                val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())

                val coverId = opfDoc.selectFirst("meta[name=cover]")?.attr("content")
                var coverHref = coverId?.let { id ->
                    opfDoc.selectFirst("item[id=$id]")?.attr("href")
                }
                if (coverHref.isNullOrBlank()) {
                    coverHref = opfDoc.selectFirst("item[properties~=cover-image]")?.attr("href")
                }
                if (coverHref.isNullOrBlank()) {
                    coverHref = opfDoc.select("item[media-type^=image/]")
                        .firstOrNull { it.attr("id").contains("cover", ignoreCase = true) ||
                            it.attr("href").contains("cover", ignoreCase = true) }
                        ?.attr("href")
                }
                if (coverHref.isNullOrBlank()) return null

                val rootDir = rootPath.substringBeforeLast('/', "")
                val fullHref = if (rootDir.isEmpty()) coverHref else "$rootDir/$coverHref"
                val normalized = normalizeZipPath(fullHref)
                val coverEntry = zip.getEntry(normalized)
                    ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(coverHref) }
                    ?: return null
                val rawBytes = zip.getInputStream(coverEntry).readBytes()
                reencodeToJpeg(rawBytes)
            }
        }.getOrNull()
    }

    private fun extractCbzCover(file: File): ByteArray? {
        return runCatching {
            ZipFile(file).use { zip ->
                val firstImage = zip.entries().asSequence()
                    .filter { !it.isDirectory && isImageFile(it.name) }
                    .sortedWith(compareBy(NaturalOrderComparator) { it.name })
                    .firstOrNull() ?: return null
                val rawBytes = zip.getInputStream(firstImage).readBytes()
                reencodeToJpeg(rawBytes)
            }
        }.getOrNull()
    }

    private fun extractCbrCover(file: File): ByteArray? {
        return runCatching {
            Archive(file).use { archive ->
                val firstHeader = archive.fileHeaders
                    .filter { !it.isDirectory && isImageFile(it.fileName) }
                    .sortedWith(compareBy(NaturalOrderComparator) { it.fileName })
                    .firstOrNull() ?: return null
                val out = ByteArrayOutputStream()
                archive.extractFile(firstHeader, out)
                reencodeToJpeg(out.toByteArray())
            }
        }.getOrNull()
    }

    private fun reencodeToJpeg(rawBytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 600) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return null
        return compressBitmap(bitmap).also { bitmap.recycle() }
    }

    private fun compressBitmap(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return out.toByteArray()
    }

    private fun isImageFile(name: String): Boolean {
        val lower = name.lowercase()
        return !lower.contains("__macosx") &&
            (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp"))
    }

    private fun normalizeZipPath(path: String): String {
        val parts = mutableListOf<String>()
        path.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(part)
            }
        }
        return parts.joinToString("/")
    }
}

object NaturalOrderComparator : Comparator<String> {
    private val chunkRegex = Regex("(\\d+|\\D+)")
    override fun compare(a: String, b: String): Int {
        val chunksA = chunkRegex.findAll(a.lowercase()).map { it.value }.toList()
        val chunksB = chunkRegex.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(chunksA.size, chunksB.size)
        for (i in 0 until count) {
            val sa = chunksA[i]
            val sb = chunksB[i]
            val na = sa.toLongOrNull()
            val nb = sb.toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else sa.compareTo(sb)
            if (cmp != 0) return cmp
        }
        return chunksA.size.compareTo(chunksB.size)
    }
}

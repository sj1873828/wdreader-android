package com.example.data.reader

import android.content.Context
import com.example.data.model.BookFormat
import com.example.di.DispatcherProvider
import com.github.junrar.Archive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

class ComicEngine(
    private val context: Context,
    private val file: File,
    private val format: BookFormat,
    private val dispatchers: DispatcherProvider,
) {
    private val pagesDir: File by lazy {
        val safeDirName = file.name.hashCode().toUInt().toString(16)
        File(context.cacheDir, "comic_pages/$safeDirName").apply { mkdirs() }
    }

    private var entryNames: List<String>? = null

    suspend fun getPageCount(): Int = withContext(dispatchers.io) {
        loadEntryNames().size
    }

    suspend fun getPageImageFile(pageIndex: Int): File? = withContext(dispatchers.io) {
        val names = loadEntryNames()
        val entryName = names.getOrNull(pageIndex) ?: return@withContext null
        val ext = entryName.substringAfterLast('.', "jpg")
        val target = File(pagesDir, "page_${pageIndex}.$ext")
        if (target.exists() && target.length() > 0) return@withContext target

        when (format) {
            BookFormat.CBZ -> {
                ZipFile(file).use { zip ->
                    val entry = zip.getEntry(entryName) ?: return@withContext null
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    }
                }
            }
            BookFormat.CBR -> {
                Archive(file).use { archive ->
                    val header = archive.fileHeaders.firstOrNull { it.fileName == entryName }
                        ?: return@withContext null
                    target.outputStream().use { output ->
                        archive.extractFile(header, output)
                    }
                }
            }
            else -> return@withContext null
        }
        target.takeIf { it.exists() && it.length() > 0 }
    }

    private fun loadEntryNames(): List<String> {
        entryNames?.let { return it }
        val list = when (format) {
            BookFormat.CBZ -> {
                ZipFile(file).use { zip ->
                    zip.entries().asSequence()
                        .filter { !it.isDirectory && isImageFile(it.name) }
                        .map { it.name }
                        .sortedWith(NaturalOrderComparator)
                        .toList()
                }
            }
            BookFormat.CBR -> {
                Archive(file).use { archive ->
                    archive.fileHeaders
                        .filter { !it.isDirectory && isImageFile(it.fileName) }
                        .map { it.fileName }
                        .sortedWith(NaturalOrderComparator)
                        .toList()
                }
            }
            else -> emptyList()
        }
        entryNames = list
        return list
    }

    private fun isImageFile(name: String): Boolean {
        val lower = name.lowercase()
        return !lower.contains("__macosx") &&
            (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp"))
    }
}

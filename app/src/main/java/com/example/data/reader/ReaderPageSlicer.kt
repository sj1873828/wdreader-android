package com.example.data.reader

import com.example.data.tts.TtsTextProcessor
import com.example.ui.reader.EpubPageContent

object ReaderPageSlicer {

    fun sliceChapterIntoPages(
        chapterIndex: Int,
        chapterTitle: String,
        blocks: List<EpubBlock>,
        fontScale: Float,
    ): List<EpubPageContent> {
        if (blocks.isEmpty()) {
            return listOf(
                EpubPageContent(
                    chapterIndex = chapterIndex,
                    chapterTitle = chapterTitle,
                    pageInChapter = 0,
                    totalPagesInChapter = 1,
                    blocks = listOf(EpubBlock.Paragraph("(Capítulo vacío)", isFirstInChapter = false)),
                ),
            )
        }

        val maxCharsPerPage = (1350f / fontScale.coerceIn(0.7f, 1.8f)).toInt().coerceIn(550, 1800)
        val pages = mutableListOf<List<EpubBlock>>()
        var currentList = mutableListOf<EpubBlock>()
        var currentChars = 0

        for (block in blocks) {
            val blockChars = when (block) {
                is EpubBlock.Heading -> block.text.length + 60
                is EpubBlock.Paragraph -> block.text.length + 30
                is EpubBlock.Quote -> block.text.length + 40
                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> 450
            }
            if (currentList.isNotEmpty() && currentChars + blockChars > maxCharsPerPage) {
                pages.add(currentList)
                currentList = mutableListOf()
                currentChars = 0
            }
            currentList.add(block)
            currentChars += blockChars
        }
        if (currentList.isNotEmpty()) {
            pages.add(currentList)
        }

        val total = pages.size
        return pages.mapIndexed { idx, sliceBlocks ->
            EpubPageContent(
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                pageInChapter = idx,
                totalPagesInChapter = total,
                blocks = sliceBlocks,
            )
        }
    }

    fun extractSentencesForSlice(slice: EpubPageContent): List<String> {
        val result = mutableListOf<String>()
        slice.blocks.forEach { block ->
            val blockText = when (block) {
                is EpubBlock.Heading -> block.text
                is EpubBlock.Paragraph -> block.text
                is EpubBlock.Quote -> block.text
                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
            }
            if (!blockText.isNullOrBlank()) {
                result.addAll(TtsTextProcessor.splitIntoSentences(blockText))
            }
        }
        return result
    }

    fun extractSlicePlainText(slice: EpubPageContent, separator: String = "\n\n"): String =
        slice.blocks.mapNotNull { block ->
            when (block) {
                is EpubBlock.Heading -> block.text
                is EpubBlock.Paragraph -> block.text
                is EpubBlock.Quote -> block.text
                is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
            }
        }.joinToString(separator)

    fun extractChaptersPlainText(
        chapters: List<List<EpubBlock>>,
        chapterIndices: List<Int>,
    ): String =
        chapterIndices.mapNotNull { idx ->
            chapters.getOrNull(idx)?.mapNotNull { block ->
                when (block) {
                    is EpubBlock.Heading -> block.text
                    is EpubBlock.Paragraph -> block.text
                    is EpubBlock.Quote -> block.text
                    is EpubBlock.ImageAsset, is EpubBlock.RemoteImage -> null
                }
            }?.joinToString("\n\n")
        }.joinToString("\n\n")

    fun parseEpubLocation(loc: String?): Pair<Int, Int> {
        if (loc.isNullOrBlank()) return 0 to 0
        val parts = loc.split(':')
        val ch = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val pg = parts.getOrNull(3)?.toIntOrNull() ?: 0
        return ch to pg
    }
}

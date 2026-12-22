package com.example.data.tts

import com.example.data.model.TtsChunkSizeMode
import kotlin.math.roundToInt

object TtsTextProcessor {
    private val multiSpaceRegex = Regex("[ \\t\\x0B\\f\\r]+")
    private val multiNewlineRegex = Regex("\\n{3,}")
    private val wordSplitRegex = Regex("\\s+")
    private val sentencePunctuationChars = charArrayOf('.', '!', '?', '…', ';', ':')

    /**
     * Limpia del texto todos los patrones configurados para excluir (Markdown, símbolos, etc.)
     * reemplazándolos por un espacio y normalizando espacios repetidos.
     */
    fun cleanExcludedPatterns(text: String, patterns: List<String>): String {
        if (text.isBlank()) return ""
        var result = text
        // Ordenar por longitud descendente para evitar reemplazos parciales (p. ej. "**" antes que "*")
        val sortedPatterns = patterns
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }

        for (pattern in sortedPatterns) {
            result = result.replace(pattern, " ")
        }
        result = multiSpaceRegex.replace(result, " ")
        result = multiNewlineRegex.replace(result, "\n\n")
        return result.trim()
    }

    /**
     * Divide un texto largo en bloques respetando párrafos y signos de puntuación (. ! ? … ; :).
     */
    fun splitTextIntoChunks(
        text: String,
        minChars: Int,
        maxChars: Int,
    ): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChars) return listOf(clean)

        val chunks = mutableListOf<String>()
        var start = 0
        val safeMax = maxChars.coerceAtLeast(300)
        val safeMin = minChars.coerceIn(200, safeMax)

        while (start < clean.length) {
            if (clean.length - start <= safeMax) {
                val tail = clean.substring(start).trim()
                if (tail.isNotEmpty()) chunks.add(tail)
                break
            }

            val hardEnd = (start + safeMax).coerceAtMost(clean.length)
            val preferredMin = (start + safeMin).coerceAtMost(hardEnd)

            var splitPos = -1

            // 1. Priorizar salto de párrafo dentro del rango [preferredMin, hardEnd]
            val paragraphBreak = clean.lastIndexOf("\n\n", hardEnd)
            if (paragraphBreak >= preferredMin) {
                splitPos = paragraphBreak + 2
            }

            // 2. Buscar salto de línea simple
            if (splitPos < 0) {
                val lineBreak = clean.lastIndexOf('\n', hardEnd)
                if (lineBreak >= preferredMin) {
                    splitPos = lineBreak + 1
                }
            }

            // 3. Buscar signos de puntuación (. ! ? … ; :) dentro de [preferredMin, hardEnd]
            if (splitPos < 0) {
                for (i in hardEnd - 1 downTo preferredMin) {
                    if (clean[i] in sentencePunctuationChars) {
                        splitPos = i + 1
                        break
                    }
                }
            }

            // 4. Si no hubo puntuación en [preferredMin, hardEnd], buscar puntuación antes de preferredMin
            if (splitPos < 0) {
                val fallbackMin = start + (safeMin / 2)
                for (i in preferredMin - 1 downTo fallbackMin) {
                    if (clean[i] in sentencePunctuationChars) {
                        splitPos = i + 1
                        break
                    }
                }
            }

            // 5. Buscar espacio en blanco más cercano
            if (splitPos < 0) {
                val spaceBreak = clean.lastIndexOf(' ', hardEnd)
                if (spaceBreak > start + 100) {
                    splitPos = spaceBreak + 1
                }
            }

            // 6. Corte exacto si no hay separadores
            if (splitPos <= start) {
                splitPos = hardEnd
            }

            val piece = clean.substring(start, splitPos).trim()
            if (piece.isNotEmpty()) {
                chunks.add(piece)
            }
            start = splitPos
            while (start < clean.length && clean[start].isWhitespace()) {
                start++
            }
        }
        return chunks
    }

    fun findSentenceRanges(text: String): List<IntRange> {
        if (text.isBlank()) return emptyList()
        val rawRanges = mutableListOf<IntRange>()
        var start = 0
        while (start < text.length && text[start].isWhitespace()) start++
        var i = start
        val closingChars = charArrayOf('"', '”', '’', '»', ')', ']')
        while (i < text.length) {
            val ch = text[i]
            val isPunct = ch in sentencePunctuationChars
            val atEnd = i == text.lastIndex
            val nextBoundary = !atEnd && (text[i + 1].isWhitespace() || text[i + 1] in closingChars)
            if (isPunct && (atEnd || nextBoundary)) {
                var endExclusive = i + 1
                while (endExclusive < text.length && text[endExclusive] in closingChars) {
                    endExclusive++
                }
                trimSentenceRange(text, start, endExclusive)?.let { rawRanges.add(it) }
                var nextStart = endExclusive
                while (nextStart < text.length && text[nextStart].isWhitespace()) nextStart++
                start = nextStart
                i = start
                continue
            }
            if (ch == '\n') {
                trimSentenceRange(text, start, i)?.let { rawRanges.add(it) }
                var nextStart = i + 1
                while (nextStart < text.length && text[nextStart].isWhitespace()) nextStart++
                start = nextStart
                i = start
                continue
            }
            i++
        }
        if (start < text.length) {
            trimSentenceRange(text, start, text.length)?.let { rawRanges.add(it) }
        }

        val finalRanges = mutableListOf<IntRange>()
        for (range in rawRanges) {
            val len = range.last - range.first + 1
            if (len <= 600) {
                finalRanges.add(range)
            } else {
                var subStart = range.first
                while (subStart <= range.last) {
                    val maxEnd = (subStart + 599).coerceAtMost(range.last)
                    if (maxEnd == range.last) {
                        trimSentenceRange(text, subStart, range.last + 1)?.let { finalRanges.add(it) }
                        break
                    }
                    var cut = text.lastIndexOf(' ', maxEnd)
                    if (cut <= subStart + 80) cut = maxEnd + 1
                    trimSentenceRange(text, subStart, cut)?.let { finalRanges.add(it) }
                    subStart = cut
                    while (subStart <= range.last && text[subStart].isWhitespace()) subStart++
                }
            }
        }
        return finalRanges
    }

    fun splitIntoSentences(text: String): List<String> =
        findSentenceRanges(text).map { range -> text.substring(range.first, range.last + 1) }

    private fun trimSentenceRange(text: String, rawStart: Int, rawEndExclusive: Int): IntRange? {
        var s = rawStart.coerceAtLeast(0)
        var e = rawEndExclusive.coerceAtMost(text.length)
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (s >= e) return null
        val sub = text.substring(s, e)
        if (!sub.any { it.isLetterOrDigit() }) return null
        return s until e
    }

    fun splitForLivePlayback(text: String, mode: TtsChunkSizeMode): List<String> =
        splitTextIntoChunks(text = text, minChars = mode.minChars, maxChars = mode.maxChars)

    fun splitForAudioExport(text: String): List<String> =
        splitTextIntoChunks(text = text, minChars = 600, maxChars = 1200)

    fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(wordSplitRegex).count { it.isNotBlank() }
    }

    /**
     * Estima los segundos restantes según el número de palabras y la velocidad actual de TTS.
     * Velocidad base promedio en voz sintetizada a 1.0x ≈ 155 palabras por minuto.
     */
    fun estimateRemainingSeconds(remainingWords: Int, speechRate: Float): Int {
        if (remainingWords <= 0) return 0
        val effectiveRate = speechRate.coerceIn(0.25f, 3.0f)
        val wordsPerSecond = (155f * effectiveRate) / 60f
        return (remainingWords / wordsPerSecond).roundToInt().coerceAtLeast(1)
    }

    fun formatDurationClock(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hrs > 0) {
            "%d:%02d:%02d".format(hrs, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    fun formatRemainingHuman(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        if (safe == 0) return "0s"
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return when {
            hrs > 0 -> "${hrs}h ${mins}m"
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}

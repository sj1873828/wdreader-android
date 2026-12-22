package com.example.data.util

import java.text.Normalizer
import java.util.Locale

object TextSearchUtils {
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val whitespaceRegex = Regex("\\s+")

    /**
     * Normaliza texto eliminando tildes/diacríticos y convirtiendo a minúsculas.
     */
    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val withoutAccents = combiningMarksRegex.replace(decomposed, "")
        return withoutAccents.lowercase(Locale.ROOT)
    }

    /**
     * Divide la consulta en palabras normalizadas.
     */
    fun tokenizeQuery(query: String): List<String> =
        normalize(query)
            .trim()
            .split(whitespaceRegex)
            .filter { it.isNotBlank() }

    /**
     * Comprueba si todas las palabras de [query] aparecen en [target],
     * sin importar tildes, mayúsculas/minúsculas ni el orden de las palabras.
     */
    fun matchesAllTokens(target: String, query: String): Boolean {
        val tokens = tokenizeQuery(query)
        if (tokens.isEmpty()) return true
        val normalizedTarget = normalize(target)
        return tokens.all { token -> normalizedTarget.contains(token) }
    }

    /**
     * Busca la posición aproximada del primer token de [query] dentro de [originalText]
     * para generar un fragmento de contexto legible.
     */
    fun findExcerpt(originalText: String, query: String, radiusBefore: Int = 38, radiusAfter: Int = 62): String? {
        val tokens = tokenizeQuery(query)
        if (tokens.isEmpty()) return null
        val normalizedTarget = normalize(originalText)
        if (!tokens.all { normalizedTarget.contains(it) }) return null

        val firstToken = tokens.first()
        val matchNormIdx = normalizedTarget.indexOf(firstToken)
        if (matchNormIdx < 0) return null

        // Aproximar índice en el texto original (en NFD sin marcas la longitud es prácticamente 1:1)
        val safeIdx = matchNormIdx.coerceIn(0, (originalText.length - 1).coerceAtLeast(0))
        val start = (safeIdx - radiusBefore).coerceAtLeast(0)
        val end = (safeIdx + firstToken.length + radiusAfter).coerceAtMost(originalText.length)
        return originalText.substring(start, end).replace('\n', ' ').trim()
    }
}

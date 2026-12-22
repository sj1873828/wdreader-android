package com.example.data.markdown

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Converts a cleaned Jsoup Element subtree to clean Markdown (equivalent to html2md),
 * preserving headings, bold/italic, links, images, blockquotes, nested lists,
 * fenced code blocks with language tags, horizontal rules, and tables.
 */
object HtmlToMarkdownConverter {

    private val whitespaceCollapseRegex = Regex("[ \\t\\r\\n]+")
    private val extraBlankLinesRegex = Regex("\\n{3,}")

    fun convert(root: Element): String {
        val sb = StringBuilder()
        renderChildren(root, sb, listDepth = 0, orderedIndex = null)
        return sb.toString()
            .replace(extraBlankLinesRegex, "\n\n")
            .trim()
    }

    private fun renderChildren(
        parent: Node,
        sb: StringBuilder,
        listDepth: Int,
        orderedIndex: Int?,
    ) {
        var olCounter = orderedIndex ?: 1
        for (child in parent.childNodes()) {
            when (child) {
                is TextNode -> {
                    val normalized = child.wholeText.replace(whitespaceCollapseRegex, " ")
                    if (normalized.isNotBlank() || (sb.isNotEmpty() && !sb.endsWith('\n') && !sb.endsWith(' '))) {
                        if (sb.endsWith('\n') && normalized.startsWith(' ')) {
                            sb.append(normalized.trimStart())
                        } else {
                            sb.append(normalized)
                        }
                    }
                }
                is Element -> {
                    if (child.tagName().equals("li", ignoreCase = true) && orderedIndex != null) {
                        renderElement(child, sb, listDepth, olCounter++)
                    } else {
                        renderElement(child, sb, listDepth, null)
                    }
                }
            }
        }
    }

    private fun renderElement(
        el: Element,
        sb: StringBuilder,
        listDepth: Int,
        liNumber: Int?,
    ) {
        when (val tag = el.tagName().lowercase()) {
            "script", "style", "noscript", "svg", "button" -> return
            "br" -> sb.append("  \n")
            "hr" -> {
                ensureBlankLine(sb)
                sb.append("---\n\n")
            }
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val level = tag.drop(1).toIntOrNull()?.coerceIn(1, 6) ?: 2
                val inner = renderInline(el).trim()
                if (inner.isNotEmpty()) {
                    ensureBlankLine(sb)
                    sb.append("#".repeat(level)).append(' ').append(inner).append("\n\n")
                }
            }
            "p", "figcaption" -> {
                val inner = renderInline(el).trim()
                if (inner.isNotEmpty()) {
                    ensureBlankLine(sb)
                    sb.append(inner).append("\n\n")
                }
            }
            "strong", "b" -> {
                val inner = renderInline(el).trim()
                if (inner.isNotEmpty()) sb.append("**").append(inner).append("**")
            }
            "em", "i" -> {
                val inner = renderInline(el).trim()
                if (inner.isNotEmpty()) sb.append("*").append(inner).append("*")
            }
            "del", "s", "strike" -> {
                val inner = renderInline(el).trim()
                if (inner.isNotEmpty()) sb.append("~~").append(inner).append("~~")
            }
            "code" -> {
                if (el.parent()?.tagName()?.equals("pre", ignoreCase = true) == true) {
                    sb.append(el.wholeText())
                } else {
                    val code = el.text().trim()
                    if (code.isNotEmpty()) {
                        if (code.contains('`')) sb.append("`` ").append(code).append(" ``")
                        else sb.append('`').append(code).append('`')
                    }
                }
            }
            "pre" -> {
                val codeEl = el.selectFirst("code")
                val lang = extractCodeLanguage(codeEl ?: el)
                val rawCode = (codeEl ?: el).wholeText().trimEnd('\n', '\r')
                if (rawCode.isNotBlank()) {
                    ensureBlankLine(sb)
                    sb.append("```").append(lang).append('\n')
                    sb.append(rawCode).append('\n')
                    sb.append("```\n\n")
                }
            }
            "a" -> {
                val href = el.attr("abs:href").ifBlank { el.attr("href") }.trim()
                val rawInner = renderInline(el).trim()
                val label = rawInner.ifEmpty { href }
                // Si el enlace envuelve únicamente una imagen Markdown, mantener la imagen limpia
                if (rawInner.startsWith("![") && rawInner.endsWith(")")) {
                    ensureBlankLine(sb)
                    sb.append(rawInner).append("\n\n")
                } else if (href.isNotEmpty() && !href.startsWith("javascript:", ignoreCase = true)) {
                    sb.append('[').append(label).append("](").append(href).append(')')
                } else {
                    sb.append(label)
                }
            }
            "img" -> {
                val widthAttr = el.attr("width").toIntOrNull()
                val heightAttr = el.attr("height").toIntOrNull()
                if ((widthAttr != null && widthAttr <= 2) || (heightAttr != null && heightAttr <= 2)) {
                    return
                }
                val src = el.attr("abs:src").ifBlank {
                    el.attr("src").ifBlank {
                        el.attr("data-src").ifBlank { el.attr("data-original") }
                    }
                }.trim().replace(" ", "%20")
                val alt = el.attr("alt").replace("\n", " ").replace("[", "").replace("]", "").trim()
                if (src.isNotEmpty() && !src.startsWith("data:", ignoreCase = true)) {
                    val standalone = el.parent()?.tagName()?.lowercase() in setOf("figure", "div", "p", "picture", "article", "section")
                    if (standalone && (sb.isEmpty() || sb.endsWith('\n'))) {
                        ensureBlankLine(sb)
                        sb.append("![").append(alt).append("](").append(src).append(")\n\n")
                    } else {
                        sb.append("![").append(alt).append("](").append(src).append(')')
                    }
                }
            }
            "blockquote" -> {
                val innerBuilder = StringBuilder()
                renderChildren(el, innerBuilder, listDepth = 0, orderedIndex = null)
                val lines = innerBuilder.toString().trim().lines()
                if (lines.any { it.isNotBlank() }) {
                    ensureBlankLine(sb)
                    lines.forEach { line ->
                        sb.append("> ").append(line.trim()).append('\n')
                    }
                    sb.append('\n')
                }
            }
            "ul" -> {
                if (listDepth == 0) ensureBlankLine(sb) else ensureNewLine(sb)
                renderChildren(el, sb, listDepth = listDepth + 1, orderedIndex = null)
                if (listDepth == 0) sb.append('\n')
            }
            "ol" -> {
                if (listDepth == 0) ensureBlankLine(sb) else ensureNewLine(sb)
                val start = el.attr("start").toIntOrNull() ?: 1
                renderChildren(el, sb, listDepth = listDepth + 1, orderedIndex = start)
                if (listDepth == 0) sb.append('\n')
            }
            "li" -> {
                ensureNewLine(sb)
                val indent = "  ".repeat((listDepth - 1).coerceAtLeast(0))
                val marker = if (liNumber != null) "$liNumber. " else "- "
                val itemBody = StringBuilder()
                renderChildren(el, itemBody, listDepth = listDepth, orderedIndex = null)
                val cleaned = itemBody.toString().trim()
                if (cleaned.isNotEmpty()) {
                    sb.append(indent).append(marker).append(cleaned).append('\n')
                }
            }
            "table" -> renderTable(el, sb)
            "div", "section", "article", "main", "figure", "details", "summary" -> {
                val beforeLen = sb.length
                renderChildren(el, sb, listDepth = listDepth, orderedIndex = null)
                if (sb.length > beforeLen) ensureNewLine(sb)
            }
            else -> renderChildren(el, sb, listDepth = listDepth, orderedIndex = null)
        }
    }

    private fun renderInline(el: Element): String {
        val inlineSb = StringBuilder()
        renderChildren(el, inlineSb, listDepth = 0, orderedIndex = null)
        return inlineSb.toString()
    }

    private fun renderTable(table: Element, sb: StringBuilder) {
        val rows = table.select("tr")
        if (rows.isEmpty()) return
        ensureBlankLine(sb)
        rows.forEachIndexed { rIdx, tr ->
            val cells = tr.select("th, td").map {
                renderInline(it).trim().replace("|", "\\|").replace("\n", " ")
            }
            if (cells.isNotEmpty()) {
                sb.append("| ").append(cells.joinToString(" | ")).append(" |\n")
                if (rIdx == 0) {
                    sb.append("| ").append(cells.joinToString(" | ") { "---" }).append(" |\n")
                }
            }
        }
        sb.append('\n')
    }

    private fun extractCodeLanguage(el: Element): String {
        val classes = "${el.className()} ${el.parent()?.className().orEmpty()}".split(' ')
        for (cls in classes) {
            val lower = cls.lowercase()
            when {
                lower.startsWith("language-") -> return lower.removePrefix("language-")
                lower.startsWith("lang-") -> return lower.removePrefix("lang-")
            }
        }
        return ""
    }

    private fun ensureNewLine(sb: StringBuilder) {
        if (sb.isNotEmpty() && !sb.endsWith('\n')) sb.append('\n')
    }

    private fun ensureBlankLine(sb: StringBuilder) {
        if (sb.isEmpty()) return
        when {
            sb.endsWith("\n\n") -> Unit
            sb.endsWith("\n") -> sb.append('\n')
            else -> sb.append("\n\n")
        }
    }
}

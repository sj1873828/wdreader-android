package com.example.data.markdown

import com.example.data.model.ParsedWebArticle
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Pure Kotlin Readability extractor built over Jsoup (mirrors Mozilla Readability / Readability4J)
 * to strip navigation, ads, scripts, and boilerplate, extracting title, author, excerpt,
 * and clean article HTML ready for Markdown conversion.
 */
object ReadabilityExtractor {

    private val unlikelyCandidatesRegex = Regex(
        "banner|breadcrumbs|combx|comment|community|cover-wrap|disqus|extra|footer|gdpr|header|legends|menu|related|remark|replies|rss|shoutbox|sidebar|skyscraper|social|sponsor|ad-break|agegate|pagination|pager|popup|yom-remote|cookie|subscribe|newsletter",
        RegexOption.IGNORE_CASE,
    )
    private val okMaybeCandidateRegex = Regex(
        "and|article|body|column|content|main|shadow|story|post|entry",
        RegexOption.IGNORE_CASE,
    )
    private val positiveRegex = Regex(
        "article|body|content|entry|hentry|h-entry|main|page|pagination|post|text|blog|story|markdown",
        RegexOption.IGNORE_CASE,
    )
    private val negativeRegex = Regex(
        "-ad-|hidden|^hid$| hid$| hid |^hid |banner|combx|comment|com-|contact|foot|footer|footnote|gdpr|masthead|media|meta|outbrain|promo|related|scroll|share|shoutbox|sidebar|skyscraper|sponsor|shopping|tags|tool|widget|nav|menu",
        RegexOption.IGNORE_CASE,
    )

    fun extract(html: String, baseUrl: String): ParsedWebArticle {
        val doc = Jsoup.parse(html, baseUrl)

        val title = extractTitle(doc)
        val author = extractAuthor(doc)
        var excerpt = extractMetaExcerpt(doc)

        // Recover lazy-loading fallback images inside <noscript> before stripping unwanted tags
        val workingDoc = doc.clone()
        unwrapNoscriptImages(workingDoc)
        stripUnwantedTags(workingDoc)
        removeUnlikelyNodes(workingDoc)
        absolutizeUrls(workingDoc, baseUrl)

        val bestContent = findBestContentElement(workingDoc) ?: workingDoc.body()
        cleanSelectedContainer(bestContent)

        if (excerpt.isNullOrBlank()) {
            excerpt = bestContent.select("p")
                .map { it.text().trim() }
                .firstOrNull { it.length >= 40 }
                ?.take(280)
        }

        // Remove duplicate leading H1 if it matches the extracted title
        val firstH1 = bestContent.selectFirst("h1")
        if (firstH1 != null && firstH1.text().trim().equals(title.trim(), ignoreCase = true)) {
            firstH1.remove()
        }

        var bodyMarkdown = HtmlToMarkdownConverter.convert(bestContent)
            .ifBlank { bestContent.text().trim() }

        // If the selected article body has no images, recover the hero/og:image from the page
        if (!bodyMarkdown.contains("![")) {
            val heroUrl = extractHeroImageUrl(doc, baseUrl)
            if (!heroUrl.isNullOrBlank()) {
                val safeAlt = title.replace("[", "").replace("]", "").trim().ifBlank { "Portada" }
                bodyMarkdown = "![$safeAlt]($heroUrl)\n\n$bodyMarkdown".trim()
            }
        }

        return ParsedWebArticle(
            url = baseUrl,
            title = title,
            author = author,
            excerpt = excerpt,
            bodyMarkdown = bodyMarkdown,
        )
    }

    private fun extractTitle(doc: Document): String {
        val ogTitle = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
        if (!ogTitle.isNullOrBlank()) return ogTitle
        val twitterTitle = doc.selectFirst("meta[name=twitter:title]")?.attr("content")?.trim()
        if (!twitterTitle.isNullOrBlank()) return twitterTitle
        val h1 = doc.selectFirst("article h1, main h1, h1")?.text()?.trim()
        if (!h1.isNullOrBlank()) return h1
        val rawTitle = doc.title().trim()
        return rawTitle
            .split(" | ", " — ", " - ", " :: ")
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?: rawTitle.ifBlank { "Artículo web" }
    }

    private fun extractAuthor(doc: Document): String? {
        val metaCandidates = listOf(
            "meta[name=author]",
            "meta[property=article:author]",
            "meta[name=byl]",
            "meta[name=dc.creator]",
            "meta[property=og:article:author]",
        )
        for (selector in metaCandidates) {
            val v = doc.selectFirst(selector)?.attr("content")?.trim()
            if (!v.isNullOrBlank() && !v.startsWith("http")) return v
        }
        val domAuthor = doc.selectFirst("[rel=author], .author, .byline, [itemprop=author] [itemprop=name]")
            ?.text()
            ?.trim()
            ?.removePrefix("By ")
            ?.removePrefix("Por ")
            ?.trim()
        return domAuthor?.takeIf { it.isNotBlank() && it.length <= 80 }
    }

    private fun extractMetaExcerpt(doc: Document): String? {
        val candidates = listOf(
            "meta[property=og:description]",
            "meta[name=description]",
            "meta[name=twitter:description]",
        )
        for (selector in candidates) {
            val v = doc.selectFirst(selector)?.attr("content")?.trim()
            if (!v.isNullOrBlank()) return v.take(300)
        }
        return null
    }

    private fun extractHeroImageUrl(doc: Document, baseUrl: String): String? {
        val selectors = listOf(
            "meta[property=og:image:secure_url]",
            "meta[property=og:image]",
            "meta[name=twitter:image:src]",
            "meta[name=twitter:image]",
            "link[rel=image_src]",
        )
        for (sel in selectors) {
            val el = doc.selectFirst(sel) ?: continue
            val attr = if (el.tagName().equals("link", true)) "href" else "content"
            val raw = el.attr(attr).trim()
            val resolved = resolveHttpUrl(raw, baseUrl)
            if (resolved != null && !isLikelyTinyOrIconUrl(resolved)) {
                return resolved
            }
        }
        return null
    }

    private fun unwrapNoscriptImages(doc: Document) {
        doc.select("noscript").forEach { noscript ->
            val innerHtml = noscript.html()
            if (innerHtml.contains("<img", ignoreCase = true)) {
                val fragment = Jsoup.parseBodyFragment(innerHtml, doc.baseUri())
                val imgs = fragment.select("img")
                if (imgs.isNotEmpty()) {
                    imgs.forEach { img -> noscript.before(img.outerHtml()) }
                    noscript.remove()
                }
            }
        }
    }

    private fun stripUnwantedTags(doc: Document) {
        doc.select(
            "script, style, noscript, iframe, canvas, svg, nav, footer, aside, form, button, input, select, textarea, dialog, template, [hidden], [aria-hidden=true]",
        ).remove()
    }

    private fun removeUnlikelyNodes(doc: Document) {
        val elements = doc.body()?.select("*").orEmpty()
        for (el in elements) {
            val tag = el.tagName().lowercase()
            if (tag == "body" || tag == "html" || tag == "article" || tag == "main" ||
                tag == "figure" || tag == "picture" || tag == "img"
            ) continue
            val matchString = "${el.className()} ${el.id()}"
            if (unlikelyCandidatesRegex.containsMatchIn(matchString) &&
                !okMaybeCandidateRegex.containsMatchIn(matchString)
            ) {
                val hasContentImg = el.selectFirst("img") != null &&
                    !Regex("comment|sidebar|footer|nav|social|cookie|ad-break|sponsor|avatar", RegexOption.IGNORE_CASE)
                        .containsMatchIn(matchString)
                if (!hasContentImg) {
                    el.remove()
                }
            }
        }
    }

    private fun absolutizeUrls(doc: Document, baseUrl: String) {
        val docBase = doc.baseUri().ifBlank { baseUrl }
        doc.select("a[href]").forEach { a ->
            val abs = a.absUrl("href").ifBlank {
                resolveHttpUrl(a.attr("href"), docBase).orEmpty()
            }
            if (abs.isNotBlank()) a.attr("href", abs)
        }
        doc.select("img").forEach { img ->
            val resolved = resolveBestImageUrl(img, docBase)
            if (!resolved.isNullOrBlank()) {
                img.attr("src", resolved)
            }
        }
    }

    private fun resolveBestImageUrl(img: Element, baseUrl: String): String? {
        val rawSrc = img.attr("src").trim()
        val usableSrc = rawSrc.takeIf { isUsableRawImageAttr(it) }
        val lazyAttrs = listOf(
            "data-src",
            "data-lazy-src",
            "data-original",
            "data-url",
            "data-actualsrc",
            "data-hi-res-src",
            "data-image",
            "data-full-url",
            "data-src-medium",
        )
        val lazyCandidate = lazyAttrs.firstNotNullOfOrNull { attr ->
            img.attr(attr).trim().takeIf { isUsableRawImageAttr(it) }
        }
        val pictureSources = img.parent()
            ?.takeIf { it.tagName().equals("picture", ignoreCase = true) }
            ?.select("source")
            .orEmpty()
        val preferredPictureSource = pictureSources
            .firstOrNull { !it.attr("type").contains("avif", ignoreCase = true) }
            ?: pictureSources.firstOrNull()
        val srcsetCandidate = parseHighestFromSrcset(
            img.attr("data-srcset").ifBlank { img.attr("srcset") },
        ) ?: preferredPictureSource?.let { source ->
            parseHighestFromSrcset(source.attr("data-srcset").ifBlank { source.attr("srcset") })
        }

        val chosen = lazyCandidate ?: srcsetCandidate ?: usableSrc ?: return null
        return resolveHttpUrl(chosen, baseUrl)
    }

    private fun isUsableRawImageAttr(raw: String): Boolean {
        if (raw.isBlank()) return false
        val lower = raw.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("about:")) return false
        if (lower.contains("spacer.gif") || lower.contains("blank.gif") || lower.contains("1x1.")) return false
        return true
    }

    private fun parseHighestFromSrcset(srcset: String): String? {
        if (srcset.isBlank()) return null
        val entries = srcset.split(',')
            .mapNotNull { part ->
                val tokens = part.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                val url = tokens.firstOrNull()?.takeIf { isUsableRawImageAttr(it) } ?: return@mapNotNull null
                val descriptor = tokens.getOrNull(1).orEmpty()
                val weight = when {
                    descriptor.endsWith("w", true) -> descriptor.dropLast(1).toDoubleOrNull() ?: 1.0
                    descriptor.endsWith("x", true) -> (descriptor.dropLast(1).toDoubleOrNull() ?: 1.0) * 1000.0
                    else -> 1.0
                }
                url to weight
            }
        return entries.maxByOrNull { it.second }?.first
    }

    private fun resolveHttpUrl(raw: String, baseUrl: String): String? {
        val cleaned = raw.trim()
        if (cleaned.isBlank() || cleaned.startsWith("data:", true) || cleaned.startsWith("javascript:", true)) {
            return null
        }
        val resolved = runCatching {
            val base = java.net.URI(baseUrl)
            if (cleaned.startsWith("//")) {
                "${base.scheme ?: "https"}:$cleaned"
            } else {
                base.resolve(cleaned).toString()
            }
        }.getOrNull() ?: cleaned
        return resolved.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }?.replace(" ", "%20")
    }

    private fun isLikelyTinyOrIconUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("favicon") || lower.endsWith(".ico") || lower.contains("1x1")
    }

    private fun findBestContentElement(doc: Document): Element? {
        val body = doc.body() ?: return null

        // Strong semantic tags take priority if rich enough
        val semanticCandidates = body.select("article, main, [role=main], .post-content, .entry-content, .article-content")
        val scored = mutableMapOf<Element, Double>()

        val paragraphs = body.select("p, pre, td, blockquote")
        for (p in paragraphs) {
            val text = p.text().trim()
            if (text.length < 25) continue

            val parent = p.parent() ?: continue
            val grandParent = parent.parent()

            val baseScore = 1.0 + text.count { it == ',' || it == ';' }.toDouble() +
                minOf((text.length / 100.0), 3.0)

            scored[parent] = (scored[parent] ?: initialWeight(parent)) + baseScore
            if (grandParent != null) {
                scored[grandParent] = (scored[grandParent] ?: initialWeight(grandParent)) + baseScore * 0.5
            }
        }

        for (sem in semanticCandidates) {
            if (sem.text().trim().length >= 120) {
                scored[sem] = (scored[sem] ?: initialWeight(sem)) + 12.0
            }
        }

        // Adjust by link density
        var best: Element? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for ((el, rawScore) in scored) {
            val ld = linkDensity(el)
            val finalScore = rawScore * (1.0 - ld)
            if (finalScore > bestScore) {
                bestScore = finalScore
                best = el
            }
        }
        return best
    }

    private fun initialWeight(el: Element): Double {
        var score = when (el.tagName().lowercase()) {
            "article" -> 10.0
            "main", "section" -> 5.0
            "div" -> 3.0
            "pre", "td", "blockquote" -> 2.0
            else -> 0.0
        }
        val clsId = "${el.className()} ${el.id()}"
        if (positiveRegex.containsMatchIn(clsId)) score += 20.0
        if (negativeRegex.containsMatchIn(clsId)) score -= 25.0
        return score
    }

    private fun linkDensity(el: Element): Double {
        val textLength = el.text().trim().length
        if (textLength == 0) return 0.0
        val linkLength = el.select("a").sumOf { it.text().trim().length }
        return (linkLength.toDouble() / textLength.toDouble()).coerceIn(0.0, 0.95)
    }

    private fun cleanSelectedContainer(root: Element) {
        val badImageWrapperRegex = Regex("avatar|icon|logo|emoji|badge|share|social|comment|ads?", RegexOption.IGNORE_CASE)
        val candidates = root.select("div, section, ul, aside").toList()
        for (el in candidates) {
            if (el === root) continue
            val text = el.text().trim()
            val hasMedia = el.selectFirst("img, pre, code") != null
            if (text.isEmpty() && !hasMedia) {
                el.remove()
                continue
            }
            val clsId = "${el.className()} ${el.id()}"
            if (negativeRegex.containsMatchIn(clsId) && !positiveRegex.containsMatchIn(clsId)) {
                val keepForImage = el.selectFirst("img") != null && !badImageWrapperRegex.containsMatchIn(clsId)
                val pCount = el.select("p").size
                if (!keepForImage && pCount <= 1 && linkDensity(el) > 0.35) {
                    el.remove()
                }
            }
        }
    }
}

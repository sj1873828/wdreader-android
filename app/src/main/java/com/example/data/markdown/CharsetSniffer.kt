package com.example.data.markdown

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object CharsetSniffer {

    private val metaCharsetRegex = Regex(
        """<meta[^>]+charset\s*=\s*["']?\s*([A-Za-z0-9._-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val headerCharsetRegex = Regex(
        """charset\s*=\s*["']?([A-Za-z0-9._-]+)""",
        RegexOption.IGNORE_CASE,
    )

    fun decode(bytes: ByteArray, contentTypeHeader: String? = null): String {
        if (bytes.isEmpty()) return ""

        // 1. BOM checks
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // 2. HTTP Content-Type header charset
        val headerCharset = contentTypeHeader?.let { header ->
            headerCharsetRegex.find(header)?.groupValues?.getOrNull(1)
        }?.let(::resolveCharsetOrNull)
        if (headerCharset != null) {
            return String(bytes, headerCharset)
        }

        // 3. HTML <meta charset="..."> sniff in first 4096 bytes
        val headAscii = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val metaCharset = metaCharsetRegex.find(headAscii)?.groupValues?.getOrNull(1)
            ?.let(::resolveCharsetOrNull)
        if (metaCharset != null) {
            return String(bytes, metaCharset)
        }

        // 4. Strict UTF-8 validation, falling back to Windows-1252 / ISO-8859-1
        return runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse {
            val win1252 = resolveCharsetOrNull("windows-1252") ?: Charsets.ISO_8859_1
            String(bytes, win1252)
        }
    }

    private fun resolveCharsetOrNull(name: String): Charset? =
        runCatching { Charset.forName(name.trim()) }.getOrNull()
}

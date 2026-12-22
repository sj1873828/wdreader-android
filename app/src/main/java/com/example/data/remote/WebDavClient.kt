package com.example.data.remote

import android.util.Xml
import com.example.data.model.WebDavConfig
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class WebDavEntry(
    val href: String,
    val decodedPath: String,
    val name: String,
    val isCollection: Boolean,
    val sizeBytes: Long,
)

class WebDavClient(
    private val baseClient: OkHttpClient,
) {
    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8" ?>
        <D:propfind xmlns:D="DAV:">
          <D:prop>
            <D:resourcetype/>
            <D:getcontentlength/>
          </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

    private fun clientFor(config: WebDavConfig): OkHttpClient {
        if (!config.trustSelfSignedSsl) return baseClient
        // Solo cuando el usuario habilita certificados autofirmados en red local
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        return baseClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private fun Request.Builder.withAuth(config: WebDavConfig): Request.Builder {
        if (config.username.isNotBlank() || config.password.isNotEmpty()) {
            header("Authorization", Credentials.basic(config.username, config.password))
        }
        return this
    }

    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.endsWith('/')) trimmed else "$trimmed/"
    }

    fun resolveUrl(config: WebDavConfig, hrefOrSubPath: String): String {
        val base = normalizeBaseUrl(config.serverUrl)
        if (hrefOrSubPath.startsWith("http://") || hrefOrSubPath.startsWith("https://")) {
            return hrefOrSubPath
        }
        if (hrefOrSubPath.startsWith("/")) {
            val uri = URI(base)
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            return "${uri.scheme}://${uri.host}$portPart$hrefOrSubPath"
        }
        return base + hrefOrSubPath
    }

    fun encodeFileName(name: String): String =
        URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    fun testConnection(config: WebDavConfig): Result<Unit> = runCatching {
        val url = normalizeBaseUrl(config.serverUrl)
        val request = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "0")
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 207) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
        }
    }

    fun ensureDirectory(config: WebDavConfig, dirName: String) {
        val segments = dirName.trim('/').split('/').filter { it.isNotBlank() }
        var accumulated = ""
        for (segment in segments) {
            accumulated += encodeFileName(segment) + "/"
            val url = resolveUrl(config, accumulated)
            val request = Request.Builder()
                .url(url)
                .method("MKCOL", null)
                .withAuth(config)
                .build()
            runCatching {
                clientFor(config).newCall(request).execute().close()
            }
        }
    }

    fun listDirectory(config: WebDavConfig, subDir: String = ""): List<WebDavEntry> {
        val targetUrl = if (subDir.isBlank()) {
            normalizeBaseUrl(config.serverUrl)
        } else {
            resolveUrl(config, subDir.trimEnd('/') + "/")
        }
        val request = Request.Builder()
            .url(targetUrl)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
            .withAuth(config)
            .build()

        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 207) {
                throw IOException("WebDAV error HTTP ${response.code}")
            }
            val xml = response.body?.string().orEmpty()
            return parsePropfindXml(xml, targetUrl)
        }
    }

    fun downloadText(config: WebDavConfig, relativePath: String): String? {
        val url = resolveUrl(config, relativePath)
        val request = Request.Builder()
            .url(url)
            .get()
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string()
        }
    }

    fun uploadText(config: WebDavConfig, relativePath: String, content: String, mimeType: String) {
        val url = resolveUrl(config, relativePath)
        val request = Request.Builder()
            .url(url)
            .put(content.toRequestBody(mimeType.toMediaType()))
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Upload failed HTTP ${response.code}")
            }
        }
    }

    fun downloadToFile(config: WebDavConfig, hrefOrPath: String, destFile: File) {
        val url = resolveUrl(config, hrefOrPath)
        val request = Request.Builder()
            .url(url)
            .get()
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Download failed HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty response body")
            val tempFile = File(destFile.parentFile, "${destFile.name}.tmp")
            body.byteStream().use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
        }
    }

    fun uploadFile(config: WebDavConfig, relativePath: String, sourceFile: File, mimeType: String) {
        val url = resolveUrl(config, relativePath)
        val request = Request.Builder()
            .url(url)
            .put(sourceFile.asRequestBody(mimeType.toMediaType()))
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Upload failed HTTP ${response.code}")
            }
        }
    }

    fun uploadBytes(config: WebDavConfig, relativePath: String, bytes: ByteArray, mimeType: String) {
        val url = resolveUrl(config, relativePath)
        val request = Request.Builder()
            .url(url)
            .put(bytes.toRequestBody(mimeType.toMediaType()))
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Upload failed HTTP ${response.code}")
            }
        }
    }

    fun delete(config: WebDavConfig, hrefOrPath: String) {
        val url = resolveUrl(config, hrefOrPath)
        val request = Request.Builder()
            .url(url)
            .delete()
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 404) {
                throw IOException("Delete failed HTTP ${response.code}")
            }
        }
    }

    fun move(config: WebDavConfig, sourceHrefOrPath: String, destinationRelativePath: String) {
        val sourceUrl = resolveUrl(config, sourceHrefOrPath)
        val destUrl = resolveUrl(config, destinationRelativePath)
        val request = Request.Builder()
            .url(sourceUrl)
            .method("MOVE", null)
            .header("Destination", destUrl)
            .header("Overwrite", "T")
            .withAuth(config)
            .build()
        clientFor(config).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Move failed HTTP ${response.code}")
            }
        }
    }

    fun buildAuthHeader(config: WebDavConfig): String? =
        if (config.username.isNotBlank() || config.password.isNotEmpty()) {
            Credentials.basic(config.username, config.password)
        } else {
            null
        }

    fun fetchWebPageBytes(url: String): Pair<ByteArray, String?> {
        val request = Request.Builder()
            .url(url)
            .get()
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            .build()
        baseClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val bytes = response.body?.bytes() ?: throw IOException("Respuesta vacía")
            return bytes to response.header("Content-Type")
        }
    }

    private fun parsePropfindXml(xml: String, requestUrl: String): List<WebDavEntry> {
        if (xml.isBlank()) return emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        val entries = mutableListOf<WebDavEntry>()
        var inResponse = false
        var currentHref = ""
        var currentIsCollection = false
        var currentSize = 0L
        var currentTag = ""

        val requestPath = runCatching { URI(requestUrl).path.trimEnd('/') }.getOrDefault("")

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tagName = parser.name?.lowercase().orEmpty()
                    currentTag = tagName
                    when (tagName) {
                        "response" -> {
                            inResponse = true
                            currentHref = ""
                            currentIsCollection = false
                            currentSize = 0L
                        }
                        "collection" -> if (inResponse) currentIsCollection = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "href" -> currentHref += text
                                "getcontentlength" -> currentSize = text.toLongOrNull() ?: currentSize
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tagName = parser.name?.lowercase().orEmpty()
                    if (tagName == "response" && inResponse) {
                        inResponse = false
                        val decoded = runCatching {
                            URLDecoder.decode(currentHref, "UTF-8")
                        }.getOrDefault(currentHref)
                        val normalizedHrefPath = runCatching {
                            URI(currentHref).path.trimEnd('/')
                        }.getOrDefault(decoded.trimEnd('/'))
                        // Excluir el propio directorio raíz listado en PROPFIND Depth:1
                        val isSelfDir = normalizedHrefPath == requestPath
                        val name = decoded.trimEnd('/').substringAfterLast('/')
                        if (!isSelfDir && name.isNotBlank()) {
                            entries.add(
                                WebDavEntry(
                                    href = currentHref,
                                    decodedPath = decoded,
                                    name = name,
                                    isCollection = currentIsCollection,
                                    sizeBytes = currentSize,
                                ),
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return entries
    }
}

package com.example.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

import com.example.data.model.LibreTranslateConfig

class LibreTranslateClient(
    private val client: OkHttpClient,
) {
    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        val base = if (trimmed.endsWith('/')) trimmed else "$trimmed/"
        return if (base.endsWith("/translate") || base.endsWith("translate")) base else "${base}translate"
    }

    fun translate(config: LibreTranslateConfig, text: String): Result<String> = runCatching {
        if (text.isBlank()) return@runCatching text
        val endpoint = normalizeUrl(config.serverUrl)
        val json = JSONObject().apply {
            put("q", text)
            put("source", config.sourceLanguage.ifBlank { "auto" })
            put("target", config.targetLanguage.ifBlank { "es" })
            put("format", "text")
            if (config.apiKey.isNotBlank()) {
                put("api_key", config.apiKey.trim())
            }
        }
        val requestBody = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(endpoint)
            .post(requestBody)
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("LibreTranslate HTTP ${response.code}: $bodyString")
            }
            val jsonResp = JSONObject(bodyString)
            if (jsonResp.has("translatedText")) {
                jsonResp.getString("translatedText")
            } else {
                bodyString
            }
        }
    }
}

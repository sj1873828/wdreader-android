package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.TtsChunkSizeMode
import com.example.data.model.TtsPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TtsPreferencesStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _preferences = MutableStateFlow(readFromPrefs())
    val preferences: StateFlow<TtsPreferences> = _preferences.asStateFlow()

    val current: TtsPreferences
        get() = _preferences.value

    fun update(transform: (TtsPreferences) -> TtsPreferences) {
        val next = transform(_preferences.value).let { raw ->
            raw.copy(
                enginePackage = raw.enginePackage?.takeIf { it.isNotBlank() },
                selectedVoiceName = raw.selectedVoiceName?.takeIf { it.isNotBlank() },
                speechRate = raw.speechRate.coerceIn(0.25f, 3.0f),
                pitch = raw.pitch.coerceIn(0.5f, 2.0f),
                excludedPatterns = raw.excludedPatterns.filter { it.isNotEmpty() }.distinct(),
            )
        }
        writeToPrefs(next)
        _preferences.value = next
    }

    fun setEnginePackage(packageName: String?) {
        update { it.copy(enginePackage = packageName, selectedVoiceName = null) }
    }

    fun setLanguageCode(code: String) {
        update { it.copy(languageCode = code, selectedVoiceName = null) }
    }

    fun setSelectedVoiceName(voiceName: String?) {
        update { it.copy(selectedVoiceName = voiceName) }
    }

    fun setSpeechRate(rate: Float) {
        update { it.copy(speechRate = rate) }
    }

    fun setPitch(pitch: Float) {
        update { it.copy(pitch = pitch) }
    }

    fun setChunkSizeMode(mode: TtsChunkSizeMode) {
        update { it.copy(chunkSizeMode = mode) }
    }

    fun toggleQuickPattern(pattern: String) {
        update { current ->
            val updated = if (pattern in current.excludedPatterns) {
                current.excludedPatterns - pattern
            } else {
                current.excludedPatterns + pattern
            }
            current.copy(excludedPatterns = updated)
        }
    }

    fun addExcludedPattern(pattern: String) {
        val cleaned = pattern.trim()
        if (cleaned.isEmpty()) return
        update { current ->
            if (cleaned in current.excludedPatterns) current
            else current.copy(excludedPatterns = current.excludedPatterns + cleaned)
        }
    }

    fun removeExcludedPattern(pattern: String) {
        update { current ->
            current.copy(excludedPatterns = current.excludedPatterns - pattern)
        }
    }

    fun setContinuousRelatosPlayback(enabled: Boolean) {
        update { it.copy(continuousRelatosPlayback = enabled) }
    }

    fun exportToJson(): String = json.encodeToString(_preferences.value)

    fun importFromJson(rawJson: String): Result<TtsPreferences> = runCatching {
        val parsed = json.decodeFromString<TtsPreferences>(rawJson.trim())
        update { parsed }
        _preferences.value
    }

    private fun readFromPrefs(): TtsPreferences {
        val engine = prefs.getString(KEY_ENGINE_PACKAGE, null)?.takeIf { it.isNotBlank() }
        val lang = prefs.getString(KEY_LANGUAGE_CODE, "") ?: ""
        val voice = prefs.getString(KEY_VOICE_NAME, null)?.takeIf { it.isNotBlank() }
        val rate = prefs.getFloat(KEY_SPEECH_RATE, 1.0f).coerceIn(0.25f, 3.0f)
        val pitch = prefs.getFloat(KEY_PITCH, 1.0f).coerceIn(0.5f, 2.0f)
        val chunkName = prefs.getString(KEY_CHUNK_MODE, TtsChunkSizeMode.RECOMMENDED.name)
        val chunkMode = TtsChunkSizeMode.entries.firstOrNull { it.name == chunkName }
            ?: TtsChunkSizeMode.RECOMMENDED
        val patternsJson = prefs.getString(KEY_EXCLUDED_PATTERNS, null)
        val patterns = if (patternsJson.isNullOrBlank()) {
            listOf("**", "###", "---")
        } else {
            runCatching { json.decodeFromString<List<String>>(patternsJson) }
                .getOrDefault(listOf("**", "###", "---"))
        }
        val continuousRelatos = prefs.getBoolean(KEY_CONTINUOUS_RELATOS, true)
        return TtsPreferences(
            enginePackage = engine,
            languageCode = lang,
            selectedVoiceName = voice,
            speechRate = rate,
            pitch = pitch,
            chunkSizeMode = chunkMode,
            excludedPatterns = patterns,
            continuousRelatosPlayback = continuousRelatos,
        )
    }

    private fun writeToPrefs(model: TtsPreferences) {
        prefs.edit()
            .putString(KEY_ENGINE_PACKAGE, model.enginePackage)
            .putString(KEY_LANGUAGE_CODE, model.languageCode)
            .putString(KEY_VOICE_NAME, model.selectedVoiceName)
            .putFloat(KEY_SPEECH_RATE, model.speechRate)
            .putFloat(KEY_PITCH, model.pitch)
            .putString(KEY_CHUNK_MODE, model.chunkSizeMode.name)
            .putString(KEY_EXCLUDED_PATTERNS, json.encodeToString(model.excludedPatterns))
            .putBoolean(KEY_CONTINUOUS_RELATOS, model.continuousRelatosPlayback)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "tts_preferences"
        private const val KEY_ENGINE_PACKAGE = "engine_package"
        private const val KEY_LANGUAGE_CODE = "language_code"
        private const val KEY_VOICE_NAME = "voice_name"
        private const val KEY_SPEECH_RATE = "speech_rate"
        private const val KEY_PITCH = "pitch"
        private const val KEY_CHUNK_MODE = "chunk_mode"
        private const val KEY_EXCLUDED_PATTERNS = "excluded_patterns"
        private const val KEY_CONTINUOUS_RELATOS = "continuous_relatos_playback"
    }
}

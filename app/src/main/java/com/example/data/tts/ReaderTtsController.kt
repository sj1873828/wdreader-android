package com.example.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.local.TtsPreferencesStore
import com.example.data.model.TtsEngineOption
import com.example.data.model.TtsPreferences
import com.example.data.model.TtsVoiceOption
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class ReaderTtsController(
    context: Context,
    private val prefsStore: TtsPreferencesStore,
) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var currentEnginePackage: String? = null

    private var pendingSentences: List<String>? = null
    private var pendingStartIndex: Int = 0
    private var pendingIsTest = false

    private var activeSentences: List<String> = emptyList()
    private var activeSentenceCursor: Int = 0
    private var currentActiveUtteranceId: String? = null
    private var currentUtteranceIsTest = false
    private var manuallyStopped = false
    private var isPausedInternal = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _currentSentenceIndex = MutableStateFlow<Int?>(null)
    val currentSentenceIndex: StateFlow<Int?> = _currentSentenceIndex.asStateFlow()

    private val _availableEngines = MutableStateFlow<List<TtsEngineOption>>(emptyList())
    val availableEngines: StateFlow<List<TtsEngineOption>> = _availableEngines.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private val _pageUtteranceCompleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pageUtteranceCompleted: SharedFlow<Unit> = _pageUtteranceCompleted.asStateFlowProxy()

    val hasPausedChunks: Boolean
        get() = synchronized(lock) {
            isPausedInternal && activeSentences.isNotEmpty() && activeSentenceCursor in activeSentences.indices
        }

    private fun <T> MutableSharedFlow<T>.asStateFlowProxy(): SharedFlow<T> = this.asSharedFlow()

    fun refreshEngines() {
        ensureEngineInitialized(prefsStore.current.enginePackage)
    }

    fun applyPreferences(prefs: TtsPreferences) {
        val targetEngine = prefs.enginePackage?.takeIf { it.isNotBlank() }
        if (tts == null || targetEngine != currentEnginePackage) {
            reinitializeEngine(targetEngine)
        } else if (isInitialized) {
            tts?.let { applyAcousticSettings(it, prefs) }
        }
    }

    fun setEngine(packageName: String?) {
        val normalized = packageName?.takeIf { it.isNotBlank() }
        prefsStore.setEnginePackage(normalized)
        reinitializeEngine(normalized)
    }

    private fun reinitializeEngine(enginePackage: String?) {
        val wasSpeaking = _isSpeaking.value
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
        currentEnginePackage = enginePackage
        if (!wasSpeaking) {
            _isSpeaking.value = false
        }
        ensureEngineInitialized(enginePackage)
    }

    fun speak(text: String, preferredEnginePackage: String? = prefsStore.current.enginePackage) {
        val sentences = TtsTextProcessor.splitIntoSentences(text)
        if (sentences.isEmpty()) {
            val prefs = effectivePrefs(preferredEnginePackage)
            val cleaned = TtsTextProcessor.cleanExcludedPatterns(text, prefs.excludedPatterns)
            if (cleaned.isBlank()) {
                _pageUtteranceCompleted.tryEmit(Unit)
                return
            }
            speakSentences(listOf(text), startIndex = 0, preferredEnginePackage = preferredEnginePackage)
            return
        }
        speakSentences(sentences = sentences, startIndex = 0, preferredEnginePackage = preferredEnginePackage)
    }

    fun speakSentences(
        sentences: List<String>,
        startIndex: Int = 0,
        preferredEnginePackage: String? = prefsStore.current.enginePackage,
    ) {
        val prefs = effectivePrefs(preferredEnginePackage)
        if (sentences.isEmpty()) {
            _currentSentenceIndex.value = null
            _pageUtteranceCompleted.tryEmit(Unit)
            return
        }

        val safeStart = startIndex.coerceIn(0, sentences.lastIndex)
        val hasAnySpeakable = (safeStart until sentences.size).any { idx ->
            TtsTextProcessor.cleanExcludedPatterns(sentences[idx], prefs.excludedPatterns).isNotBlank()
        }
        if (!hasAnySpeakable) {
            _currentSentenceIndex.value = null
            _pageUtteranceCompleted.tryEmit(Unit)
            return
        }

        val targetEngine = prefs.enginePackage?.takeIf { it.isNotBlank() }
        if (targetEngine != currentEnginePackage && tts != null) {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isInitialized = false
            currentEnginePackage = targetEngine
        } else if (tts == null) {
            currentEnginePackage = targetEngine
        }

        synchronized(lock) {
            manuallyStopped = false
            isPausedInternal = false
            pendingIsTest = false
            pendingSentences = sentences
            pendingStartIndex = safeStart
        }

        if (tts == null) {
            _isSpeaking.value = true
            ensureEngineInitialized(currentEnginePackage)
        } else if (isInitialized) {
            synchronized(lock) {
                pendingSentences = null
            }
            tts?.let { applyAcousticSettings(it, prefs) }
            enqueueSentencesAndSpeak(sentences, safeStart, prefs, isTest = false)
        } else {
            _isSpeaking.value = true
        }
    }

    fun speakTestPhrase(phrase: String) {
        val prefs = prefsStore.current
        val cleaned = TtsTextProcessor.cleanExcludedPatterns(phrase, prefs.excludedPatterns)
        if (cleaned.isBlank()) return

        synchronized(lock) {
            manuallyStopped = false
            isPausedInternal = false
            pendingIsTest = true
            pendingSentences = listOf(cleaned)
            pendingStartIndex = 0
        }

        if (tts == null) {
            _isSpeaking.value = true
            ensureEngineInitialized(prefs.enginePackage)
        } else if (isInitialized) {
            synchronized(lock) { pendingSentences = null }
            tts?.let { applyAcousticSettings(it, prefs) }
            enqueueSentencesAndSpeak(listOf(cleaned), 0, prefs, isTest = true)
        } else {
            _isSpeaking.value = true
        }
    }

    fun stepSentence(delta: Int): Boolean {
        val prefs = prefsStore.current
        val nextCursor: Int
        synchronized(lock) {
            if (activeSentences.isEmpty()) return false
            val target = activeSentenceCursor + delta
            if (target < 0 || target >= activeSentences.size) return false
            manuallyStopped = false
            isPausedInternal = false
            currentUtteranceIsTest = false
            nextCursor = target
        }
        tts?.let { applyAcousticSettings(it, prefs) }
        return speakSentenceFrom(nextCursor, prefs)
    }

    fun pause() {
        synchronized(lock) {
            if (!_isSpeaking.value && activeSentences.isEmpty()) return
            isPausedInternal = true
            manuallyStopped = true
            currentActiveUtteranceId = null
        }
        tts?.stop()
        _isSpeaking.value = false
    }

    fun resume(): Boolean {
        val prefs = prefsStore.current
        val cursorToResume: Int
        synchronized(lock) {
            if (!isPausedInternal || activeSentences.isEmpty()) {
                isPausedInternal = false
                return false
            }
            cursorToResume = activeSentenceCursor.coerceIn(0, activeSentences.lastIndex)
            isPausedInternal = false
            manuallyStopped = false
            currentUtteranceIsTest = false
        }
        tts?.let { applyAcousticSettings(it, prefs) }
        return speakSentenceFrom(cursorToResume, prefs)
    }

    fun stop() {
        synchronized(lock) {
            manuallyStopped = true
            isPausedInternal = false
            pendingSentences = null
            pendingStartIndex = 0
            activeSentences = emptyList()
            activeSentenceCursor = 0
            currentActiveUtteranceId = null
        }
        tts?.stop()
        _isSpeaking.value = false
        _currentSentenceIndex.value = null
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }

    private fun effectivePrefs(preferredEnginePackage: String?): TtsPreferences {
        return prefsStore.current.let {
            val overridePkg = preferredEnginePackage?.takeIf { p -> p.isNotBlank() }
            if (overridePkg != null && overridePkg != it.enginePackage) {
                it.copy(enginePackage = overridePkg)
            } else {
                it
            }
        }
    }

    private fun ensureEngineInitialized(enginePackage: String?) {
        if (tts != null) return
        val onInit = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.let { engine ->
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    val engineList = runCatching {
                        engine.engines.map {
                            TtsEngineOption(packageName = it.name, label = it.label)
                        }
                    }.getOrDefault(emptyList())
                    _availableEngines.value = engineList

                    applyAcousticSettings(engine, prefsStore.current)
                    refreshAvailableVoices(engine)

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                            val idx = parseSentenceIndex(utteranceId)
                            if (idx != null) {
                                _currentSentenceIndex.value = idx
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            val prefs = prefsStore.current
                            var shouldEmitCompleted = false
                            var isTest = false
                            var nextToSpeak: Pair<Int, String>? = null
                            synchronized(lock) {
                                if (manuallyStopped || isPausedInternal) return
                                if (utteranceId != null && utteranceId != currentActiveUtteranceId) return
                                isTest = currentUtteranceIsTest
                                var nextIdx = activeSentenceCursor + 1
                                while (nextIdx < activeSentences.size) {
                                    val candidate = TtsTextProcessor.cleanExcludedPatterns(
                                        activeSentences[nextIdx],
                                        prefs.excludedPatterns,
                                    )
                                    if (candidate.isNotBlank()) {
                                        activeSentenceCursor = nextIdx
                                        val id = buildUtteranceId(nextIdx, isTest)
                                        currentActiveUtteranceId = id
                                        nextToSpeak = nextIdx to candidate
                                        break
                                    }
                                    nextIdx++
                                }
                                if (nextToSpeak == null) {
                                    currentActiveUtteranceId = null
                                    shouldEmitCompleted = true
                                }
                            }

                            val item = nextToSpeak
                            if (item != null) {
                                val (idx, text) = item
                                _currentSentenceIndex.value = if (isTest) null else idx
                                val id = synchronized(lock) { currentActiveUtteranceId }
                                if (id != null) {
                                    _isSpeaking.value = true
                                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
                                }
                            } else if (shouldEmitCompleted) {
                                if (isTest) {
                                    _isSpeaking.value = false
                                } else {
                                    _pageUtteranceCompleted.tryEmit(Unit)
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            val stopped = synchronized(lock) { manuallyStopped || isPausedInternal }
                            if (!stopped) {
                                _isSpeaking.value = false
                            }
                        }
                    })

                    isInitialized = true
                    val queuedPair = synchronized(lock) {
                        val queued = pendingSentences
                        val start = pendingStartIndex
                        val isTest = pendingIsTest
                        pendingSentences = null
                        if (queued != null) Triple(queued, start, isTest) else null
                    }
                    if (queuedPair != null) {
                        enqueueSentencesAndSpeak(
                            sentences = queuedPair.first,
                            startIndex = queuedPair.second,
                            prefs = prefsStore.current,
                            isTest = queuedPair.third,
                        )
                    }
                }
            } else {
                _isSpeaking.value = false
            }
        }

        tts = if (enginePackage.isNullOrBlank()) {
            TextToSpeech(appContext, onInit)
        } else {
            TextToSpeech(appContext, onInit, enginePackage)
        }
    }

    private fun applyAcousticSettings(engine: TextToSpeech, prefs: TtsPreferences) {
        val locale = if (prefs.languageCode.isBlank()) {
            Locale.getDefault()
        } else {
            Locale.forLanguageTag(prefs.languageCode)
        }
        val langResult = engine.setLanguage(locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallbackSpanish = Locale("es", "ES")
            val esRes = engine.setLanguage(fallbackSpanish)
            if (esRes == TextToSpeech.LANG_MISSING_DATA || esRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }
        }

        engine.setSpeechRate(prefs.speechRate.coerceIn(0.25f, 3.0f))
        engine.setPitch(prefs.pitch.coerceIn(0.5f, 2.0f))

        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        refreshAvailableVoices(engine)

        val targetVoiceName = prefs.selectedVoiceName
        if (!targetVoiceName.isNullOrBlank()) {
            voices.firstOrNull { it.name == targetVoiceName }?.let { matched ->
                runCatching { engine.voice = matched }
            }
        } else if (prefs.languageCode.isNotBlank()) {
            val firstMatch = findMatchingVoices(voices, prefs.languageCode).firstOrNull()
            if (firstMatch != null) {
                runCatching { engine.voice = firstMatch }
            }
        }
    }

    private fun refreshAvailableVoices(engine: TextToSpeech) {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val mapped = voices
            .sortedWith(compareBy<Voice> { it.locale.language }.thenBy { it.isNetworkConnectionRequired }.thenBy { it.name })
            .map { voice ->
                val langLabel = voice.locale.displayName.replaceFirstChar { it.uppercase() }
                val onlineTag = if (voice.isNetworkConnectionRequired) " [Online]" else ""
                TtsVoiceOption(
                    name = voice.name,
                    label = "${voice.name.substringAfterLast('#').substringAfterLast('-')} ($langLabel)$onlineTag",
                    localeTag = voice.locale.toLanguageTag(),
                    languageCode = voice.locale.language,
                    isOnline = voice.isNetworkConnectionRequired,
                )
            }
        _availableVoices.value = mapped
    }

    private fun findMatchingVoices(voices: Set<Voice>, languageCode: String): List<Voice> {
        val norm = languageCode.lowercase(Locale.ROOT)
        val langPrefix = norm.substringBefore('-')
        return voices.filter { v ->
            val vTag = v.locale.toLanguageTag().lowercase(Locale.ROOT)
            val vLang = v.locale.language.lowercase(Locale.ROOT)
            val vName = v.name.lowercase(Locale.ROOT)
            val vDisplay = v.locale.displayName.lowercase(Locale.ROOT)
            when (langPrefix) {
                "es" -> vLang == "es" || vLang == "spa" || vName.contains("spa") ||
                    vDisplay.contains("español") || vDisplay.contains("spanish") || vTag.startsWith("es")
                else -> vLang == langPrefix || vTag.startsWith(langPrefix) || vName.contains(langPrefix)
            }
        }.sortedBy { it.isNetworkConnectionRequired }
    }

    private fun enqueueSentencesAndSpeak(
        sentences: List<String>,
        startIndex: Int,
        prefs: TtsPreferences,
        isTest: Boolean,
    ) {
        synchronized(lock) {
            activeSentences = sentences
            activeSentenceCursor = startIndex.coerceIn(0, sentences.lastIndex)
            currentUtteranceIsTest = isTest
            currentActiveUtteranceId = null
        }
        val started = speakSentenceFrom(startIndex, prefs)
        if (!started && !isTest) {
            _currentSentenceIndex.value = null
            _pageUtteranceCompleted.tryEmit(Unit)
        }
    }

    private fun speakSentenceFrom(startIdx: Int, prefs: TtsPreferences): Boolean {
        var resolvedIdx = -1
        var resolvedText = ""
        var resolvedId = ""
        var isTest = false
        synchronized(lock) {
            isTest = currentUtteranceIsTest
            var idx = startIdx.coerceAtLeast(0)
            while (idx < activeSentences.size) {
                val cleaned = if (isTest) {
                    activeSentences[idx]
                } else {
                    TtsTextProcessor.cleanExcludedPatterns(activeSentences[idx], prefs.excludedPatterns)
                }
                if (cleaned.isNotBlank()) {
                    activeSentenceCursor = idx
                    resolvedIdx = idx
                    resolvedText = cleaned
                    resolvedId = buildUtteranceId(idx, isTest)
                    currentActiveUtteranceId = resolvedId
                    break
                }
                idx++
            }
            if (resolvedIdx < 0) {
                currentActiveUtteranceId = null
            }
        }
        if (resolvedIdx < 0) return false
        _currentSentenceIndex.value = if (isTest) null else resolvedIdx
        _isSpeaking.value = true
        tts?.speak(resolvedText, TextToSpeech.QUEUE_FLUSH, Bundle(), resolvedId)
        return true
    }

    private fun buildUtteranceId(sentenceIndex: Int, isTest: Boolean): String =
        if (isTest) "test:${UUID.randomUUID()}" else "sent:$sentenceIndex:${UUID.randomUUID()}"

    private fun parseSentenceIndex(utteranceId: String?): Int? {
        if (utteranceId == null || !utteranceId.startsWith("sent:")) return null
        return utteranceId.removePrefix("sent:").substringBefore(':').toIntOrNull()
    }
}


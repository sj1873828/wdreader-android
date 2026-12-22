package com.example.data.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.local.AudiobookProgressEntity
import com.example.data.local.WdReaderDatabase
import com.example.data.model.AudiobookGroup
import com.example.data.model.AudiobookPlaybackState
import com.example.data.model.ReadingSessionSource
import com.example.data.model.TimelineEventType
import com.example.data.repository.LibraryRepository
import com.example.data.tts.TtsPlaybackCoordinator
import com.example.data.tts.TtsRemoteCommand
import com.example.service.AudiobookPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class AudiobookPlaybackManager(
    context: Context,
    private val database: WdReaderDatabase,
    private val libraryRepository: LibraryRepository,
    private val ttsPlaybackCoordinator: TtsPlaybackCoordinator,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(AudiobookPlaybackState())
    val state: StateFlow<AudiobookPlaybackState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var currentGroup: AudiobookGroup? = null

    private var playSessionStartMs: Long = 0L
    private var lastPersistedTickAt: Long = 0L

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (_state.value.isPlaying) {
                    pause(reasonLabel = "Interrumpido por el sistema")
                }
            }
        }
    }

    fun openAudiobook(group: AudiobookGroup, autoPlay: Boolean = false) {
        val current = _state.value
        if (current.isActive && current.audiobookKey == group.key && mediaPlayer != null) {
            currentGroup = group
            _state.update {
                it.copy(
                    audiobookTitle = group.title,
                    coverPath = group.coverPath ?: it.coverPath,
                    remoteCoverUrl = group.remoteCoverUrl ?: it.remoteCoverUrl,
                    episodes = group.episodes,
                )
            }
            if (autoPlay && !current.isPlaying) resume()
            return
        }

        currentGroup = group
        val startIdx = group.currentEpisodeIndex.coerceIn(0, (group.episodes.size - 1).coerceAtLeast(0))
        val startPos = group.currentPositionMs.coerceAtLeast(0L)
        _state.update {
            AudiobookPlaybackState(
                isActive = true,
                isPlaying = false,
                isLoadingTrack = true,
                audiobookKey = group.key,
                audiobookTitle = group.title,
                bookSubtitle = group.title,
                coverPath = group.coverPath,
                remoteCoverUrl = group.remoteCoverUrl,
                episodes = group.episodes,
                currentEpisodeIndex = startIdx,
                positionMs = startPos,
                durationMs = group.episodes.getOrNull(startIdx)?.durationMs ?: 0L,
                playbackSpeed = group.playbackSpeed.coerceIn(0.5f, 2.5f),
                timerActive = it.timerActive,
                timerRemainingSeconds = it.timerRemainingSeconds,
            )
        }
        prepareAndLoadEpisode(startIdx, startPos, autoPlay)
    }

    fun selectEpisode(index: Int, autoPlay: Boolean = true) {
        val episodes = _state.value.episodes
        if (index !in episodes.indices) return
        flushSessionDuration()
        prepareAndLoadEpisode(index, 0L, autoPlay)
    }

    private fun prepareAndLoadEpisode(index: Int, startPosMs: Long, autoPlay: Boolean) {
        val stateSnap = _state.value
        val episode = stateSnap.episodes.getOrNull(index) ?: return

        scope.launch {
            if (autoPlay) {
                ttsPlaybackCoordinator.dispatchCommand(TtsRemoteCommand.Stop)
            }
            _state.update {
                it.copy(
                    isLoadingTrack = true,
                    currentEpisodeIndex = index,
                    positionMs = startPosMs,
                    errorMessage = null,
                )
            }

            val fileResult = libraryRepository.ensureAudiobookEpisodeFile(stateSnap.audiobookKey, episode)
            val file: File = fileResult.getOrElse { err ->
                _state.update {
                    it.copy(
                        isLoadingTrack = false,
                        isPlaying = false,
                        errorMessage = err.localizedMessage ?: "No se pudo cargar el audio",
                    )
                }
                return@launch
            }

            releasePlayerOnly()
            val player = MediaPlayer()
            mediaPlayer = player
            runCatching {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(file.absolutePath)
                player.setOnPreparedListener { mp ->
                    val realDur = mp.duration.toLong().coerceAtLeast(episode.durationMs)
                    val safeSeek = startPosMs.coerceIn(0L, (realDur - 500L).coerceAtLeast(0L))
                    if (safeSeek > 0L) {
                        runCatching { mp.seekTo(safeSeek.toInt()) }
                    }
                    applySpeedToPlayer(mp, _state.value.playbackSpeed)

                    // Actualizar duración real si el episodio no la tenía aún
                    val updatedEpisodes = _state.value.episodes.toMutableList()
                    if (index in updatedEpisodes.indices && updatedEpisodes[index].durationMs <= 0L && realDur > 0L) {
                        updatedEpisodes[index] = updatedEpisodes[index].copy(durationMs = realDur)
                    }

                    _state.update {
                        it.copy(
                            isActive = true,
                            isLoadingTrack = false,
                            episodes = updatedEpisodes,
                            durationMs = realDur,
                            positionMs = safeSeek,
                        )
                    }
                    if (autoPlay) {
                        startPlaybackInternal()
                    } else {
                        persistProgress()
                    }
                }
                player.setOnCompletionListener {
                    flushSessionDuration()
                    val currIdx = _state.value.currentEpisodeIndex
                    val eps = _state.value.episodes
                    if (currIdx + 1 < eps.size) {
                        prepareAndLoadEpisode(currIdx + 1, 0L, autoPlay = true)
                    } else {
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        positionTickerJob?.cancel()
                        persistProgress()
                        startOrUpdateService()
                    }
                }
                player.setOnErrorListener { _, _, _ ->
                    _state.update {
                        it.copy(
                            isLoadingTrack = false,
                            isPlaying = false,
                            errorMessage = "Error reproduciendo el archivo de audio",
                        )
                    }
                    true
                }
                player.prepareAsync()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoadingTrack = false,
                        isPlaying = false,
                        errorMessage = err.localizedMessage ?: "No se pudo abrir el audio",
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val st = _state.value
        if (st.isLoadingTrack) return
        if (st.isPlaying) {
            pause()
        } else {
            resume()
        }
    }

    fun resume() {
        val mp = mediaPlayer
        if (mp == null) {
            val st = _state.value
            if (st.episodes.isNotEmpty()) {
                prepareAndLoadEpisode(st.currentEpisodeIndex, st.positionMs, autoPlay = true)
            }
            return
        }
        ttsPlaybackCoordinator.dispatchCommand(TtsRemoteCommand.Stop)
        startPlaybackInternal()
    }

    private fun startPlaybackInternal() {
        val mp = mediaPlayer ?: return
        requestAudioFocus()
        runCatching {
            applySpeedToPlayer(mp, _state.value.playbackSpeed)
            mp.start()
        }.onSuccess {
            playSessionStartMs = System.currentTimeMillis()
            _state.update { it.copy(isActive = true, isPlaying = true, errorMessage = null) }
            startPositionTicker()
            startOrUpdateService()
            logAudiobookTimelineEvent(
                type = TimelineEventType.AUDIOBOOK_PLAY,
                detail = "Reproducido · Audiolibro",
            )
        }
    }

    fun pause(reasonLabel: String = "Pausado · Audiolibro") {
        val mp = mediaPlayer
        if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
            runCatching { mp.pause() }
        }
        flushSessionDuration()
        val currentPos = runCatching { mp?.currentPosition?.toLong() }.getOrNull() ?: _state.value.positionMs
        _state.update { it.copy(isPlaying = false, positionMs = currentPos) }
        positionTickerJob?.cancel()
        persistProgress()
        startOrUpdateService()
        logAudiobookTimelineEvent(
            type = TimelineEventType.AUDIOBOOK_PAUSE,
            detail = reasonLabel,
        )
    }

    fun seekToMs(targetMs: Long) {
        val mp = mediaPlayer ?: return
        val dur = _state.value.durationMs.coerceAtLeast(0L)
        val clamped = targetMs.coerceIn(0L, dur)
        runCatching { mp.seekTo(clamped.toInt()) }
        _state.update { it.copy(positionMs = clamped) }
        persistProgress()
    }

    fun skipSeconds(deltaSeconds: Int) {
        val st = _state.value
        val target = st.positionMs + deltaSeconds * 1000L
        if (target < 0L && st.currentEpisodeIndex > 0) {
            val prevIdx = st.currentEpisodeIndex - 1
            val prevDur = st.episodes.getOrNull(prevIdx)?.durationMs ?: 0L
            val prevTarget = (prevDur + target).coerceAtLeast(0L)
            prepareAndLoadEpisode(prevIdx, prevTarget, autoPlay = st.isPlaying)
        } else {
            seekToMs(target)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.5f, 2.5f)
        _state.update { it.copy(playbackSpeed = safeSpeed) }
        mediaPlayer?.let { applySpeedToPlayer(it, safeSpeed) }
        persistProgress()
    }

    fun cyclePlaybackSpeed() {
        val steps = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 0.75f)
        val current = _state.value.playbackSpeed
        val idx = steps.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        val next = steps[(idx + 1) % steps.size]
        setPlaybackSpeed(next)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
            return
        }
        val totalSeconds = minutes.coerceAtMost(120) * 60
        _state.update { it.copy(timerActive = true, timerRemainingSeconds = totalSeconds) }
        logAudiobookTimelineEvent(
            type = TimelineEventType.TIMER_ON,
            detail = "Temporizador activado ($minutes min)",
        )
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                _state.update { it.copy(timerRemainingSeconds = remaining) }
            }
            _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
            logAudiobookTimelineEvent(
                type = TimelineEventType.TIMER_ENDED,
                detail = "Temporizador finalizado",
            )
            pause(reasonLabel = "Pausado por temporizador")
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
    }

    fun stop() {
        flushSessionDuration()
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        persistProgress()
        releasePlayerOnly()
        abandonAudioFocus()
        _state.value = AudiobookPlaybackState()
        stopService()
    }

    private fun applySpeedToPlayer(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = player.playbackParams
                params.speed = speed
                player.playbackParams = params
            }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (true) {
                delay(300L)
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (playing) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
                    val dur = runCatching { mp.duration.toLong() }.getOrDefault(_state.value.durationMs)
                        .coerceAtLeast(_state.value.durationMs)
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }

                    val now = System.currentTimeMillis()
                    if (now - lastPersistedTickAt > 5_000L) {
                        lastPersistedTickAt = now
                        persistProgress()
                    }
                }
            }
        }
    }

    private fun persistProgress() {
        val st = _state.value
        if (st.audiobookKey.isBlank()) return
        scope.launch(Dispatchers.IO) {
            database.bookDao().upsertAudiobookProgress(
                AudiobookProgressEntity(
                    bookKey = st.audiobookKey,
                    currentEpisodeIndex = st.currentEpisodeIndex,
                    positionMs = st.positionMs,
                    totalDurationMs = st.totalBookDurationMs,
                    playbackSpeed = st.playbackSpeed,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun flushSessionDuration() {
        val start = playSessionStartMs
        if (start <= 0L) return
        playSessionStartMs = 0L
        val elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        val bookName = currentGroup?.bookFileName ?: _state.value.audiobookKey
        if (elapsedSec >= 3L && bookName.isNotBlank()) {
            scope.launch(Dispatchers.IO) {
                libraryRepository.recordReadingSession(
                    fileName = bookName,
                    durationSeconds = elapsedSec,
                    source = ReadingSessionSource.AUDIOBOOK,
                    startTimestamp = start,
                )
            }
        }
    }

    private fun logAudiobookTimelineEvent(type: TimelineEventType, detail: String) {
        val st = _state.value
        val targetName = currentGroup?.bookFileName ?: st.audiobookKey
        if (targetName.isBlank()) return
        val epNum = st.currentEpisodeIndex + 1
        val posLabel = "Ep. $epNum · ${formatClock(st.positionMs)}"
        scope.launch(Dispatchers.IO) {
            libraryRepository.recordTimelineEvent(
                fileName = targetName,
                eventType = type,
                detailLabel = detail,
                positionLabel = posLabel,
                loc = null,
                page = 0,
                episodeIndex = st.currentEpisodeIndex,
                positionMs = st.positionMs,
            )
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            runCatching { audioManager.requestAudioFocus(req) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN,
                )
            }
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.abandonAudioFocus(focusListener) }
        }
    }

    private fun releasePlayerOnly() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun startOrUpdateService() {
        val intent = Intent(appContext, AudiobookPlaybackService::class.java).apply {
            action = AudiobookPlaybackService.ACTION_SYNC_STATE
        }
        runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    private fun stopService() {
        val intent = Intent(appContext, AudiobookPlaybackService::class.java).apply {
            action = AudiobookPlaybackService.ACTION_STOP
        }
        runCatching {
            appContext.startService(intent)
        }
    }

    companion object {
        fun formatClock(ms: Long): String {
            val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }
    }
}

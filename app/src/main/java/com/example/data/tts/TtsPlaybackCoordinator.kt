package com.example.data.tts

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.data.model.GlobalTtsPlaybackState
import com.example.service.TtsPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface TtsRemoteCommand {
    data object TogglePlayPause : TtsRemoteCommand
    data object Pause : TtsRemoteCommand
    data object Resume : TtsRemoteCommand
    data object NextSentence : TtsRemoteCommand
    data object PrevSentence : TtsRemoteCommand
    data object NextPage : TtsRemoteCommand
    data object PrevPage : TtsRemoteCommand
    data object Stop : TtsRemoteCommand
}

class TtsPlaybackCoordinator(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(GlobalTtsPlaybackState())
    val state: StateFlow<GlobalTtsPlaybackState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<TtsRemoteCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<TtsRemoteCommand> = _commands.asSharedFlow()

    private var elapsedTickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    fun onBookPlaybackStarted(
        bookFileName: String,
        bookTitle: String,
        chapterLabel: String,
        remainingWords: Int,
        speechRate: Float,
        showFooterPlayer: Boolean = _state.value.showFooterPlayer,
    ) {
        val isNewBook = _state.value.bookFileName != bookFileName
        val remainingSec = TtsTextProcessor.estimateRemainingSeconds(remainingWords, speechRate)
        _state.update { current ->
            current.copy(
                isActive = true,
                isPlaying = true,
                isPaused = false,
                bookFileName = bookFileName,
                bookTitle = bookTitle,
                chapterLabel = chapterLabel,
                elapsedSeconds = if (isNewBook || !current.isActive) 0 else current.elapsedSeconds,
                remainingWords = remainingWords,
                remainingBookSeconds = remainingSec,
                showFooterPlayer = showFooterPlayer,
            )
        }
        startElapsedTicker()
        startOrUpdateService()
    }

    fun updateBookContext(
        chapterLabel: String,
        remainingWords: Int,
        speechRate: Float,
    ) {
        val remainingSec = TtsTextProcessor.estimateRemainingSeconds(remainingWords, speechRate)
        _state.update {
            it.copy(
                chapterLabel = chapterLabel,
                remainingWords = remainingWords,
                remainingBookSeconds = remainingSec,
            )
        }
        if (_state.value.isActive) {
            startOrUpdateService()
        }
    }

    fun setShowFooterPlayer(show: Boolean) {
        _state.update { it.copy(showFooterPlayer = show) }
    }

    fun onPlaybackPaused() {
        elapsedTickerJob?.cancel()
        _state.update {
            it.copy(
                isActive = true,
                isPlaying = false,
                isPaused = true,
            )
        }
        startOrUpdateService()
    }

    fun onPlaybackResumed() {
        _state.update {
            it.copy(
                isActive = true,
                isPlaying = true,
                isPaused = false,
            )
        }
        startElapsedTicker()
        startOrUpdateService()
    }

    fun onPlaybackStopped() {
        elapsedTickerJob?.cancel()
        _state.update {
            it.copy(
                isActive = false,
                isPlaying = false,
                isPaused = false,
                elapsedSeconds = 0,
            )
        }
        stopService()
    }

    fun dispatchCommand(command: TtsRemoteCommand) {
        _commands.tryEmit(command)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
            return
        }
        val totalSeconds = minutes.coerceAtMost(120) * 60
        _state.update { it.copy(timerActive = true, timerRemainingSeconds = totalSeconds) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                _state.update { it.copy(timerRemainingSeconds = remaining) }
            }
            _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
            dispatchCommand(TtsRemoteCommand.Stop)
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _state.update { it.copy(timerActive = false, timerRemainingSeconds = 0) }
    }

    private fun startElapsedTicker() {
        elapsedTickerJob?.cancel()
        elapsedTickerJob = scope.launch {
            while (true) {
                delay(1_000L)
                _state.update { current ->
                    if (current.isActive && current.isPlaying && !current.isPaused) {
                        current.copy(
                            elapsedSeconds = current.elapsedSeconds + 1,
                            remainingBookSeconds = (current.remainingBookSeconds - 1).coerceAtLeast(0),
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private fun startOrUpdateService() {
        val intent = Intent(appContext, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_SYNC_STATE
        }
        runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    private fun stopService() {
        val intent = Intent(appContext, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_STOP_SERVICE
        }
        runCatching {
            appContext.startService(intent)
        }
    }
}

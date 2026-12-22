package com.example.data.audio

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.data.model.AudioExportFormat
import com.example.data.model.AudioExportState
import com.example.service.AudioExportService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentLinkedQueue

data class AudioExportJob(
    val id: String,
    val bookFileName: String,
    val title: String,
    val rawText: String,
    val format: AudioExportFormat,
)

class AudioExportCoordinator(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val pendingJobs = ConcurrentLinkedQueue<AudioExportJob>()

    private val _state = MutableStateFlow(AudioExportState())
    val state: StateFlow<AudioExportState> = _state.asStateFlow()

    fun enqueueExport(
        bookFileName: String,
        title: String,
        rawText: String,
        format: AudioExportFormat,
    ) {
        val job = AudioExportJob(
            id = "job_${System.currentTimeMillis()}",
            bookFileName = bookFileName,
            title = AudioExportHelper.sanitizeFileName(title, maxLen = 50),
            rawText = rawText,
            format = format,
        )
        pendingJobs.add(job)
        val intent = Intent(appContext, AudioExportService::class.java).apply {
            action = AudioExportService.ACTION_START_EXPORT
        }
        runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    fun pollNextJob(): AudioExportJob? = pendingJobs.poll()

    fun clearPendingJobs() {
        pendingJobs.clear()
    }

    fun updateState(state: AudioExportState) {
        _state.value = state
    }

    fun cancelActiveExport() {
        clearPendingJobs()
        val intent = Intent(appContext, AudioExportService::class.java).apply {
            action = AudioExportService.ACTION_CANCEL_EXPORT
        }
        runCatching { appContext.startService(intent) }
    }
}

package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.ServiceCompat
import com.example.WdReaderApplication
import com.example.data.audio.AudioExportCoordinator
import com.example.data.audio.AudioExportHelper
import com.example.data.audio.AudioExportJob
import com.example.data.local.ExportedAudioEntity
import com.example.data.model.AudioExportState
import com.example.data.model.TtsPreferences
import com.example.data.tts.TtsTextProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AudioExportService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var coordinator: AudioExportCoordinator
    private var activeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as WdReaderApplication).appContainer
        coordinator = container.audioExportCoordinator
        AudioExportNotificationHelper.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_EXPORT -> {
                coordinator.clearPendingJobs()
                activeJob?.cancel()
                coordinator.updateState(
                    AudioExportState(
                        isExporting = false,
                        statusMessage = "Conversión cancelada",
                    ),
                )
                releaseWakeLock()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_EXPORT, null -> {
                val initialNotif = AudioExportNotificationHelper.buildProgressNotification(
                    context = this,
                    title = "Preparando audio...",
                    statusMessage = "Iniciando motor de voz",
                    currentChunk = 0,
                    totalChunks = 0,
                )
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                ServiceCompat.startForeground(
                    this,
                    AudioExportNotificationHelper.PROGRESS_NOTIFICATION_ID,
                    initialNotif,
                    fgsType,
                )
                ensureWorkerRunning()
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureWorkerRunning() {
        if (activeJob?.isActive == true) return
        acquireWakeLock()
        activeJob = serviceScope.launch {
            try {
                while (true) {
                    val job = coordinator.pollNextJob() ?: break
                    processExportJob(job)
                }
            } finally {
                releaseWakeLock()
                withContext(Dispatchers.Main) {
                    ServiceCompat.stopForeground(
                        this@AudioExportService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE,
                    )
                    stopSelf()
                }
            }
        }
    }

    private suspend fun processExportJob(job: AudioExportJob) {
        val container = (application as WdReaderApplication).appContainer
        val ttsPrefs = container.ttsPreferencesStore.current
        val appSettings = container.settingsRepository.getSettings()
        val tempDir = File(cacheDir, "audio_chunks_${System.currentTimeMillis()}").apply { mkdirs() }
        val tempChunkFiles = mutableListOf<File>()
        val tempMergedPcm = File(tempDir, "merged.pcm")
        var synthTts: TextToSpeech? = null

        try {
            val cleaned = TtsTextProcessor.cleanExcludedPatterns(job.rawText, ttsPrefs.excludedPatterns)
            val chunks = TtsTextProcessor.splitForAudioExport(cleaned)
            if (chunks.isEmpty()) {
                error("No hay texto legible para convertir a audio")
            }

            coordinator.updateState(
                AudioExportState(
                    isExporting = true,
                    title = job.title,
                    bookTitle = job.bookFileName.substringBeforeLast('.'),
                    currentChunk = 0,
                    totalChunks = chunks.size,
                    progressFraction = 0f,
                    statusMessage = "Preparando motor de voz...",
                ),
            )
            AudioExportNotificationHelper.showProgress(
                context = this,
                title = job.title,
                statusMessage = "Preparando motor de voz...",
                currentChunk = 0,
                totalChunks = chunks.size,
            )

            val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
            synthTts = createConfiguredTts(ttsPrefs, pendingUtterances)

            for ((index, chunkText) in chunks.withIndex()) {
                val step = index + 1
                val msg = "Sintetizando bloque $step de ${chunks.size}..."
                val fraction = index.toFloat() / chunks.size.toFloat()
                coordinator.updateState(
                    AudioExportState(
                        isExporting = true,
                        title = job.title,
                        bookTitle = job.bookFileName.substringBeforeLast('.'),
                        currentChunk = step,
                        totalChunks = chunks.size,
                        progressFraction = fraction,
                        statusMessage = msg,
                    ),
                )
                AudioExportNotificationHelper.showProgress(
                    context = this,
                    title = job.title,
                    statusMessage = msg,
                    currentChunk = index,
                    totalChunks = chunks.size,
                )

                val chunkFile = File(tempDir, "chunk_%04d.wav".format(index))
                synthesizeSingleChunk(synthTts, chunkText, chunkFile, pendingUtterances)
                if (chunkFile.exists() && chunkFile.length() > 44) {
                    tempChunkFiles.add(chunkFile)
                }
            }

            if (tempChunkFiles.isEmpty()) {
                error("El motor TTS no generó datos de audio")
            }

            coordinator.updateState(
                AudioExportState(
                    isExporting = true,
                    title = job.title,
                    bookTitle = job.bookFileName.substringBeforeLast('.'),
                    currentChunk = chunks.size,
                    totalChunks = chunks.size,
                    progressFraction = 0.92f,
                    statusMessage = "Uniendo y codificando ${job.format.extension.uppercase()}...",
                ),
            )
            AudioExportNotificationHelper.showProgress(
                context = this,
                title = job.title,
                statusMessage = "Codificando archivo ${job.format.extension.uppercase()}...",
                currentChunk = chunks.size,
                totalChunks = chunks.size,
            )

            val headerInfo = AudioExportHelper.mergeWavChunks(tempChunkFiles, tempMergedPcm)
            val bookFolder = AudioExportHelper.sanitizeRemoteFolderName(job.bookFileName)
            val outputDir = AudioExportHelper.getBookAudioDirectory(this, job.bookFileName)
            val finalFileName = "${job.title}.${job.format.extension}"
            val finalFile = File(outputDir, finalFileName)

            AudioExportHelper.exportToFormat(
                pcmFile = tempMergedPcm,
                outputFile = finalFile,
                format = job.format,
                header = headerInfo,
            )

            // Guardar portada del libro como cover.jpg en la raíz del directorio de audios
            val coverFile = AudioExportHelper.ensureBookCoverInAudioDir(
                context = this,
                database = container.database,
                coverExtractor = container.coverExtractor,
                bookFileName = job.bookFileName,
                targetAudioDir = outputDir,
            )

            val durationMs = AudioExportHelper.getAudioDurationMs(
                file = finalFile,
                pcmBytesLength = tempMergedPcm.length(),
                header = headerInfo,
            )

            // Si el usuario eligió una carpeta personalizada SAF, copiar audio y cover.jpg allí
            val customUri = appSettings.customAudioDirUri?.let { treeUri ->
                AudioExportHelper.copyToBookFolderSafDirectory(
                    context = this,
                    treeUriString = treeUri,
                    bookFolderName = bookFolder,
                    sourceAudioFile = finalFile,
                    displayName = finalFileName,
                    mimeType = job.format.mimeType,
                    coverFile = coverFile,
                )
            }

            val insertedId = container.database.bookDao().insertAudio(
                ExportedAudioEntity(
                    bookFileName = job.bookFileName,
                    title = job.title,
                    formatName = job.format.name,
                    filePath = finalFile.absolutePath,
                    fileUri = customUri,
                    durationMs = durationMs,
                    fileSizeBytes = finalFile.length(),
                    createdAt = System.currentTimeMillis(),
                    remoteSyncedPath = null,
                ),
            )

            var syncedToWebDav = false
            if (appSettings.autoSyncAudioWebDav) {
                coordinator.updateState(
                    AudioExportState(
                        isExporting = true,
                        title = job.title,
                        bookTitle = job.bookFileName.substringBeforeLast('.'),
                        currentChunk = chunks.size,
                        totalChunks = chunks.size,
                        progressFraction = 0.97f,
                        statusMessage = "Subiendo a WebDAV (audios/)...",
                    ),
                )
                AudioExportNotificationHelper.showProgress(
                    context = this,
                    title = job.title,
                    statusMessage = "Subiendo a WebDAV...",
                    currentChunk = chunks.size,
                    totalChunks = chunks.size,
                )

                val encodedFolder = container.webDavClient.encodeFileName(bookFolder)
                val remoteDir = "audios/$bookFolder/"
                val remotePath = "audios/$encodedFolder/" +
                    container.webDavClient.encodeFileName(finalFileName)
                val remoteCoverPath = "audios/$encodedFolder/cover.jpg"

                val uploadRes = runCatching {
                    container.webDavClient.ensureDirectory(appSettings.webDavConfig, remoteDir)
                    container.webDavClient.uploadFile(
                        config = appSettings.webDavConfig,
                        relativePath = remotePath,
                        sourceFile = finalFile,
                        mimeType = job.format.mimeType,
                    )
                    if (coverFile != null && coverFile.exists() && coverFile.length() > 0L) {
                        runCatching {
                            container.webDavClient.uploadFile(
                                config = appSettings.webDavConfig,
                                relativePath = remoteCoverPath,
                                sourceFile = coverFile,
                                mimeType = "image/jpeg",
                            )
                        }
                    }
                }
                if (uploadRes.isSuccess) {
                    syncedToWebDav = true
                    container.database.bookDao().updateAudioRemotePath(insertedId, remotePath)
                }
            }

            coordinator.updateState(
                AudioExportState(
                    isExporting = false,
                    title = job.title,
                    bookTitle = job.bookFileName.substringBeforeLast('.'),
                    currentChunk = chunks.size,
                    totalChunks = chunks.size,
                    progressFraction = 1f,
                    statusMessage = if (syncedToWebDav) {
                        "Audio exportado y subido a WebDAV"
                    } else {
                        "Audio exportado correctamente"
                    },
                    lastCompletedPath = finalFile.absolutePath,
                ),
            )
            AudioExportNotificationHelper.showCompleted(this, finalFileName, syncedToWebDav)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            val message = err.localizedMessage ?: "Error durante la conversión"
            coordinator.updateState(
                AudioExportState(
                    isExporting = false,
                    title = job.title,
                    errorMessage = message,
                    statusMessage = message,
                ),
            )
            AudioExportNotificationHelper.showError(this, job.title, message)
        } finally {
            runCatching {
                synthTts?.stop()
                synthTts?.shutdown()
            }
            tempChunkFiles.forEach { runCatching { it.delete() } }
            runCatching { tempMergedPcm.delete() }
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private suspend fun createConfiguredTts(
        prefs: TtsPreferences,
        pendingUtterances: ConcurrentHashMap<String, CompletableDeferred<Unit>>,
    ): TextToSpeech = withTimeout(25_000L) {
        suspendCancellableCoroutine { cont ->
            var engineRef: TextToSpeech? = null
            val listener = TextToSpeech.OnInitListener { status ->
                val engine = engineRef
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    val locale = if (prefs.languageCode.isBlank()) {
                        Locale.getDefault()
                    } else {
                        Locale.forLanguageTag(prefs.languageCode)
                    }
                    val langRes = engine.setLanguage(locale)
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.language = Locale("es", "ES")
                    }
                    engine.setSpeechRate(prefs.speechRate.coerceIn(0.25f, 3.0f))
                    engine.setPitch(prefs.pitch.coerceIn(0.5f, 2.0f))

                    if (!prefs.selectedVoiceName.isNullOrBlank()) {
                        runCatching { engine.voices }.getOrNull()
                            ?.firstOrNull { it.name == prefs.selectedVoiceName }
                            ?.let { matched -> runCatching { engine.voice = matched } }
                    }

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId != null) {
                                pendingUtterances.remove(utteranceId)?.complete(Unit)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId != null) {
                                pendingUtterances.remove(utteranceId)
                                    ?.completeExceptionally(IllegalStateException("Error de síntesis TTS"))
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (utteranceId != null) {
                                pendingUtterances.remove(utteranceId)
                                    ?.completeExceptionally(IllegalStateException("Error TTS ($errorCode)"))
                            }
                        }
                    })

                    if (cont.isActive) cont.resume(engine)
                } else {
                    runCatching { engine?.shutdown() }
                    if (cont.isActive) {
                        cont.resumeWithException(IllegalStateException("No se pudo inicializar el motor TTS"))
                    }
                }
            }

            val instance = if (prefs.enginePackage.isNullOrBlank()) {
                TextToSpeech(applicationContext, listener)
            } else {
                TextToSpeech(applicationContext, listener, prefs.enginePackage)
            }
            engineRef = instance
            cont.invokeOnCancellation {
                runCatching { instance.shutdown() }
            }
        }
    }

    private suspend fun synthesizeSingleChunk(
        tts: TextToSpeech,
        chunkText: String,
        targetFile: File,
        pendingUtterances: ConcurrentHashMap<String, CompletableDeferred<Unit>>,
    ) {
        val utteranceId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Unit>()
        pendingUtterances[utteranceId] = deferred

        val params = Bundle()
        val enqueueStatus = tts.synthesizeToFile(chunkText, params, targetFile, utteranceId)
        if (enqueueStatus != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            error("No se pudo encolar bloque de síntesis")
        }

        try {
            withTimeout(60_000L) {
                deferred.await()
            }
        } catch (t: Throwable) {
            pendingUtterances.remove(utteranceId)
            throw t
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wdreader:audio_export")
                .apply { setReferenceCounted(false) }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_EXPORT = "com.example.action.AUDIO_EXPORT_START"
        const val ACTION_CANCEL_EXPORT = "com.example.action.AUDIO_EXPORT_CANCEL"
    }
}

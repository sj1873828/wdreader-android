package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.WdReaderApplication
import com.example.data.model.GlobalTtsPlaybackState
import com.example.data.tts.TtsPlaybackCoordinator
import com.example.data.tts.TtsRemoteCommand
import com.example.data.tts.TtsTextProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TtsPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var coordinator: TtsPlaybackCoordinator
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSession
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var pausedByTransientFocus: Boolean = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocus = false
                hasAudioFocus = false
                coordinator.dispatchCommand(TtsRemoteCommand.Pause)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val cur = coordinator.state.value
                if (cur.isActive && cur.isPlaying && !cur.isPaused) {
                    pausedByTransientFocus = true
                    coordinator.dispatchCommand(TtsRemoteCommand.Pause)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (pausedByTransientFocus) {
                    pausedByTransientFocus = false
                    coordinator.dispatchCommand(TtsRemoteCommand.Resume)
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausedByTransientFocus = false
                coordinator.dispatchCommand(TtsRemoteCommand.Pause)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as WdReaderApplication).appContainer
        coordinator = container.ttsPlaybackCoordinator
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        createNotificationChannel()
        initMediaSession()
        ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        observePlaybackState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                pausedByTransientFocus = false
                abandonAudioFocus()
                releaseWakeLock()
                coordinator.dispatchCommand(TtsRemoteCommand.Stop)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                pausedByTransientFocus = false
                coordinator.dispatchCommand(TtsRemoteCommand.TogglePlayPause)
            }
            ACTION_PREV -> coordinator.dispatchCommand(TtsRemoteCommand.PrevSentence)
            ACTION_NEXT -> coordinator.dispatchCommand(TtsRemoteCommand.NextSentence)
            Intent.ACTION_MEDIA_BUTTON -> handleMediaButtonIntent(intent)
            ACTION_SYNC_STATE, null -> {
                val state = coordinator.state.value
                if (state.isActive && state.isPlaying && !state.isPaused) {
                    requestAudioFocus()
                }
                updateWakeLock(state)
                val notification = buildNotification(state)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            }
        }
        return START_STICKY
    }

    private fun observePlaybackState() {
        serviceScope.launch {
            coordinator.state.collectLatest { state ->
                if (!state.isActive) {
                    pausedByTransientFocus = false
                    abandonAudioFocus()
                    releaseWakeLock()
                    stopForegroundCompat()
                    stopSelf()
                    return@collectLatest
                }
                if (state.isPlaying && !state.isPaused) {
                    requestAudioFocus()
                }
                updateWakeLock(state)
                updateMediaSession(state)
                notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
            }
        }
    }

    private fun initMediaSession() {
        val mediaButtonPendingIntent = serviceActionIntent(Intent.ACTION_MEDIA_BUTTON, 9)
        mediaSession = MediaSession(this, "WdReaderTtsSession").apply {
            @Suppress("DEPRECATION")
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
            )
            setMediaButtonReceiver(mediaButtonPendingIntent)
            setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    if (handleMediaButtonIntent(mediaButtonIntent)) return true
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }

                override fun onPlay() {
                    pausedByTransientFocus = false
                    requestAudioFocus()
                    coordinator.dispatchCommand(TtsRemoteCommand.Resume)
                }

                override fun onPause() {
                    pausedByTransientFocus = false
                    coordinator.dispatchCommand(TtsRemoteCommand.Pause)
                }

                override fun onSkipToNext() {
                    coordinator.dispatchCommand(TtsRemoteCommand.NextSentence)
                }

                override fun onSkipToPrevious() {
                    coordinator.dispatchCommand(TtsRemoteCommand.PrevSentence)
                }

                override fun onStop() {
                    pausedByTransientFocus = false
                    abandonAudioFocus()
                    coordinator.dispatchCommand(TtsRemoteCommand.Stop)
                }
            })
            isActive = true
        }
    }

    private fun handleMediaButtonIntent(intent: Intent): Boolean {
        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        } ?: return false
        if (keyEvent.action != KeyEvent.ACTION_DOWN) return false

        return when (keyEvent.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                pausedByTransientFocus = false
                coordinator.dispatchCommand(TtsRemoteCommand.TogglePlayPause)
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                pausedByTransientFocus = false
                requestAudioFocus()
                coordinator.dispatchCommand(TtsRemoteCommand.Resume)
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                pausedByTransientFocus = false
                coordinator.dispatchCommand(TtsRemoteCommand.Pause)
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                coordinator.dispatchCommand(TtsRemoteCommand.NextSentence)
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                coordinator.dispatchCommand(TtsRemoteCommand.PrevSentence)
                true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                pausedByTransientFocus = false
                abandonAudioFocus()
                coordinator.dispatchCommand(TtsRemoteCommand.Stop)
                true
            }
            else -> false
        }
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
        hasAudioFocus = false
    }

    private fun updateMediaSession(state: GlobalTtsPlaybackState) {
        val playbackStateCode = if (state.isPlaying && !state.isPaused) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(playbackStateCode, state.elapsedSeconds * 1000L, 1f)
                .build(),
        )
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.bookTitle.ifBlank { "wdreader" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, state.chapterLabel)
                .build(),
        )
    }

    private fun buildNotification(state: GlobalTtsPlaybackState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_ACTIVE_TTS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevPending = serviceActionIntent(ACTION_PREV, 1)
        val playPausePending = serviceActionIntent(ACTION_PLAY_PAUSE, 2)
        val nextPending = serviceActionIntent(ACTION_NEXT, 3)
        val stopPending = serviceActionIntent(ACTION_STOP_SERVICE, 4)

        val isPlaying = state.isPlaying && !state.isPaused
        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (isPlaying) "Pausar" else "Reanudar"

        val elapsedText = TtsTextProcessor.formatDurationClock(state.elapsedSeconds)
        val remainingText = if (state.remainingBookSeconds > 0) {
            "Restan ~${TtsTextProcessor.formatRemainingHuman(state.remainingBookSeconds)}"
        } else {
            state.chapterLabel
        }
        val subLine = "$elapsedText · $remainingText"

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.drawable.ic_notification_book)
            .setContentTitle(state.bookTitle.ifBlank { "Lectura en voz alta" })
            .setContentText(state.chapterLabel.ifBlank { subLine })
            .setSubText(subLine)
            .setContentIntent(openAppIntent)
            .setOngoing(isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFF111113.toInt())
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    "Frase ant.",
                    prevPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, playPauseIcon),
                    playPauseLabel,
                    playPausePending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "Frase sig.",
                    nextPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Detener",
                    stopPending,
                ).build(),
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setColorized(true)
        }

        return builder.build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun updateWakeLock(state: GlobalTtsPlaybackState) {
        if (state.isActive && state.isPlaying && !state.isPaused) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wdreader:tts_playback")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // Hasta 4 horas máximo por seguridad
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reproducción de lectura por voz",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controles para pausar, reanudar y navegar mientras escuchas un libro"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        abandonAudioFocus()
        releaseWakeLock()
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SYNC_STATE = "com.example.action.TTS_SYNC_STATE"
        const val ACTION_PLAY_PAUSE = "com.example.action.TTS_PLAY_PAUSE"
        const val ACTION_PREV = "com.example.action.TTS_PREV"
        const val ACTION_NEXT = "com.example.action.TTS_NEXT"
        const val ACTION_STOP_SERVICE = "com.example.action.TTS_STOP"

        private const val CHANNEL_ID = "wdreader_tts_playback"
        private const val NOTIFICATION_ID = 4101
    }
}

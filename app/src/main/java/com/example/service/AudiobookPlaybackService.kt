package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.WdReaderApplication
import com.example.data.audio.AudiobookPlaybackManager
import com.example.data.model.AudiobookPlaybackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class AudiobookPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: AudiobookPlaybackManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var mediaSession: MediaSession
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as WdReaderApplication).appContainer
        manager = container.audiobookPlaybackManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        createNotificationChannel()
        initMediaSession()
        observeState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseWakeLock()
                manager.stop()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> manager.togglePlayPause()
            ACTION_REWIND_30 -> manager.skipSeconds(-30)
            ACTION_FORWARD_30 -> manager.skipSeconds(30)
            ACTION_SYNC_STATE, null -> {
                val st = manager.state.value
                updateWakeLock(st)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(st), fgsType)
            }
        }
        return START_STICKY
    }

    private fun observeState() {
        serviceScope.launch {
            manager.state.collectLatest { st ->
                if (!st.isActive) {
                    releaseWakeLock()
                    ServiceCompat.stopForeground(
                        this@AudiobookPlaybackService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE,
                    )
                    stopSelf()
                    return@collectLatest
                }
                updateWakeLock(st)
                updateMediaSession(st)
                notificationManager.notify(NOTIFICATION_ID, buildNotification(st))
            }
        }
    }

    private fun initMediaSession() {
        mediaSession = MediaSession(this, "WdReaderAudiobookSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = manager.resume()
                override fun onPause() = manager.pause()
                override fun onRewind() = manager.skipSeconds(-30)
                override fun onFastForward() = manager.skipSeconds(30)
                override fun onSeekTo(pos: Long) = manager.seekToMs(pos)
                override fun onStop() = manager.stop()
            })
            isActive = true
        }
    }

    private fun updateMediaSession(state: AudiobookPlaybackState) {
        val code = if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(code, state.positionMs, state.playbackSpeed)
                .build(),
        )
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.currentEpisode?.title ?: state.audiobookTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, state.audiobookTitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
                .build(),
        )
    }

    private fun buildNotification(state: AudiobookPlaybackState): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rewindPending = actionIntent(ACTION_REWIND_30, 11)
        val playPausePending = actionIntent(ACTION_PLAY_PAUSE, 12)
        val forwardPending = actionIntent(ACTION_FORWARD_30, 13)
        val stopPending = actionIntent(ACTION_STOP, 14)

        val playPauseIcon = if (state.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (state.isPlaying) "Pausar" else "Reanudar"
        val epTitle = state.currentEpisode?.title ?: state.audiobookTitle
        val timeInfo = "${AudiobookPlaybackManager.formatClock(state.positionMs)} / ${AudiobookPlaybackManager.formatClock(state.durationMs)}"

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val largeIcon = state.coverPath
            ?.let(::File)
            ?.takeIf { it.exists() && it.length() > 0L }
            ?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }

        builder
            .setSmallIcon(R.drawable.ic_notification_book)
            .setContentTitle(state.audiobookTitle.ifBlank { "Audiolibro" })
            .setContentText(epTitle)
            .setSubText(timeInfo)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_rew),
                    "-30s",
                    rewindPending,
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
                    Icon.createWithResource(this, android.R.drawable.ic_media_ff),
                    "+30s",
                    forwardPending,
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

        return builder.build()
    }

    private fun actionIntent(action: String, code: Int): PendingIntent {
        val intent = Intent(this, AudiobookPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun updateWakeLock(state: AudiobookPlaybackState) {
        if (state.isActive && state.isPlaying) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wdreader:audiobook_playback")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reproducción de audiolibros",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controles multimedia para reproducir audiolibros en segundo plano"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        mediaSession.isActive = false
        mediaSession.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SYNC_STATE = "com.example.action.AUDIOBOOK_SYNC"
        const val ACTION_PLAY_PAUSE = "com.example.action.AUDIOBOOK_PLAY_PAUSE"
        const val ACTION_REWIND_30 = "com.example.action.AUDIOBOOK_REWIND_30"
        const val ACTION_FORWARD_30 = "com.example.action.AUDIOBOOK_FORWARD_30"
        const val ACTION_STOP = "com.example.action.AUDIOBOOK_STOP"

        private const val CHANNEL_ID = "wdreader_audiobook_playback"
        private const val NOTIFICATION_ID = 4103
    }
}

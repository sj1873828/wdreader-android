package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

object AudioExportNotificationHelper {
    const val CHANNEL_ID = "wdreader_audio_export"
    const val PROGRESS_NOTIFICATION_ID = 4201
    const val RESULT_NOTIFICATION_ID = 4202

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Conversión a audio",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Progreso al convertir libros y capítulos en archivos de audio"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun buildProgressNotification(
        context: Context,
        title: String,
        statusMessage: String,
        currentChunk: Int,
        totalChunks: Int,
    ): Notification {
        ensureChannel(context)
        val openAppPending = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelPending = PendingIntent.getService(
            context,
            11,
            Intent(context, AudioExportService::class.java).apply {
                action = AudioExportService.ACTION_CANCEL_EXPORT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val indeterminate = totalChunks <= 0
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_book)
            .setContentTitle("Convirtiendo a audio: $title")
            .setContentText(statusMessage)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPending)
            .setProgress(totalChunks.coerceAtLeast(1), currentChunk.coerceAtLeast(0), indeterminate)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancelar",
                cancelPending,
            )
            .build()
    }

    fun showProgress(
        context: Context,
        title: String,
        statusMessage: String,
        currentChunk: Int,
        totalChunks: Int,
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            PROGRESS_NOTIFICATION_ID,
            buildProgressNotification(context, title, statusMessage, currentChunk, totalChunks),
        )
    }

    fun showCompleted(context: Context, fileName: String, syncedToWebDav: Boolean) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openAppPending = PendingIntent.getActivity(
            context,
            12,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val detail = if (syncedToWebDav) {
            "$fileName guardado y subido a WebDAV"
        } else {
            "$fileName guardado en el dispositivo"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_book)
            .setContentTitle("Audio exportado")
            .setContentText(detail)
            .setAutoCancel(true)
            .setContentIntent(openAppPending)
            .build()
        nm.notify(RESULT_NOTIFICATION_ID, notification)
    }

    fun showError(context: Context, title: String, reason: String) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_book)
            .setContentTitle("Error al exportar audio: $title")
            .setContentText(reason)
            .setAutoCancel(true)
            .build()
        nm.notify(RESULT_NOTIFICATION_ID, notification)
    }
}

package com.nekospeak.tts.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat

/** Foreground notification lifetime for framework playback, not in-app recorder or download jobs. */
internal class ForegroundPlayback(private val service: Service) {
    private companion object {
        const val TAG = "NekoTtsService"
        const val FG_CHANNEL_ID = "tts_playback"
        const val FG_NOTIFICATION_ID = 4001
    }
    @Volatile private var foregroundPlaybackActive = false

    fun start(
        reqId: Int,
        textSnippet: String = "",
    ) {
        if (foregroundPlaybackActive) return
        try {
            val manager = service.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel =
                    NotificationChannel(
                        FG_CHANNEL_ID,
                        "NekoSpeak Playback",
                        NotificationManager.IMPORTANCE_LOW,
                    )
                manager?.createNotificationChannel(channel)
            }

            val displayText =
                if (textSnippet.isNotBlank()) {
                    "Reading: \"${textSnippet.take(60).replace("\n", " ").trim()}…\""
                } else {
                    "Generating speech audio"
                }

            val notification =
                NotificationCompat
                    .Builder(service, FG_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                    .setContentTitle("NekoSpeak is speaking")
                    .setContentText(displayText)
                    .setOngoing(true)
                    .setCategory(android.app.Notification.CATEGORY_SERVICE)
                    .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                service.startForeground(
                    FG_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                service.startForeground(FG_NOTIFICATION_ID, notification)
            }
            foregroundPlaybackActive = true
            Log.v(TAG, "[$reqId] Foreground playback enabled")
        } catch (t: Throwable) {
            Log.w(TAG, "[$reqId] Unable to enter foreground playback", t)
        }
    }

    fun stop() {
        if (!foregroundPlaybackActive) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                service.stopForeground(true)
            }
        } catch (_: Throwable) {
        } finally {
            foregroundPlaybackActive = false
        }
    }
}

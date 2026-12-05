package com.laragon.android.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.laragon.android.LaragonApp
import com.laragon.android.MainActivity
import com.laragon.android.R

class LaragonForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as LaragonApp).controller
        if (intent?.action == ACTION_STOP_ALL) {
            controller.stopAll()
            stopSelf()
            return START_NOT_STICKY
        }

        val state = controller.runtimeState.value
        val statusParts = buildList {
            if (state.httpRunning) add("HTTP :${state.httpPort}")
            if (state.phpRunning) add("PHP :${state.phpPort}")
            if (state.mariaDbRunning) add("MariaDB :${state.mariaDbPort}")
            if (state.smtpRunning) add("SMTP :${state.smtpPort}")
        }
        val text = if (statusParts.isEmpty()) {
            "Laragon services active"
        } else {
            statusParts.joinToString(" • ")
        }

        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LaragonForegroundService::class.java).apply {
                action = ACTION_STOP_ALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.laragon_on)
            .setContentTitle("Laragon for Android")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop All", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Laragon Local Servers",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps embedded HTTP, PHP, MariaDB, and SMTP servers running"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "laragon_services"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_OR_UPDATE = "com.laragon.android.START_OR_UPDATE"
        const val ACTION_STOP_ALL = "com.laragon.android.STOP_ALL"
    }
}

package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class NovaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val liveChannel = NotificationChannel(
                LIVE_SESSION_CHANNEL_ID,
                getString(R.string.notification_channel_live),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active Nova Live voice, camera, and screen sharing sessions"
                setShowBadge(false)
            }
            manager?.createNotificationChannel(liveChannel)
        }
    }

    companion object {
        const val LIVE_SESSION_CHANNEL_ID = "nova_live_session_channel"
    }
}

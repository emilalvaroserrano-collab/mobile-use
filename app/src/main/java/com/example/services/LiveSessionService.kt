package com.example.services

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NovaApplication
import com.example.R

class LiveSessionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val withProjection = intent?.getBooleanExtra(EXTRA_MEDIA_PROJECTION, false) == true
        val withCamera = intent?.getBooleanExtra(EXTRA_CAMERA, false) == true
        val notification = buildNotification(withProjection)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (withCamera) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (withProjection) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        return START_STICKY
    }

    private fun buildNotification(withProjection: Boolean) =
        NotificationCompat.Builder(this, NovaApplication.LIVE_SESSION_CHANNEL_ID)
            .setSmallIcon(R.drawable.nova_app_icon_1797831611076)
            .setContentTitle(getString(R.string.notification_live_title))
            .setContentText(
                if (withProjection) "Screen sharing and live voice active."
                else getString(R.string.notification_live_text)
            )
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notification_action_stop),
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, LiveSessionService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4041
        const val ACTION_STOP = "com.example.ACTION_STOP_LIVE_SERVICE"
        const val EXTRA_MEDIA_PROJECTION = "extra_media_projection"
        const val EXTRA_CAMERA = "extra_camera"

        fun start(context: Context, withCamera: Boolean = false, withProjection: Boolean = false) {
            val intent = Intent(context, LiveSessionService::class.java).apply {
                putExtra(EXTRA_CAMERA, withCamera)
                putExtra(EXTRA_MEDIA_PROJECTION, withProjection)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveSessionService::class.java))
        }
    }
}

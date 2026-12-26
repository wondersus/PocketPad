package com.dathaze.pocketpad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class PadConnectionService : Service() {
    private val session get() = application as PadApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            session.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }
        val local = ContextCompat.getContextForLanguage(this)
        val channel = NotificationChannel(CHANNEL, local.getString(R.string.pad_channel),
            NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, PadConnectionService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_pp_bluetooth)
            .setContentTitle(local.getString(R.string.pad_running))
            .setContentText(local.getString(R.string.pad_running_detail))
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, local.getString(R.string.action_disconnect), stop).build())
            .build()
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else 0
            ServiceCompat.startForeground(this, 34, notice, type)
        } catch (_: SecurityException) {
            session.protectionFailed()
            stopSelf()
        } catch (_: IllegalStateException) {
            session.protectionFailed()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        session.closeSession()
        stopSelf()
    }

    private companion object {
        const val CHANNEL = "controller"
        const val STOP = "com.dathaze.pocketpad.local.DISCONNECT"
    }
}

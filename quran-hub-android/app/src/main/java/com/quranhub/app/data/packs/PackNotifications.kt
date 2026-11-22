package com.quranhub.app.data.packs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.quranhub.app.R

/** Notification shown when WorkManager runs a pack or recitation download in the foreground. */
object PackNotifications {
    const val ID = 4201
    private const val CHANNEL = "downloads"

    fun progress(context: Context, title: Int = R.string.downloading_mushaf): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW),
            )
        }
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, CHANNEL)
        else Notification.Builder(context)
        return builder
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(title))
            .setOngoing(true)
            .build()
    }
}

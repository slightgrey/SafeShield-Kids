package com.vincelayte.kidshield.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.vincelayte.kidshield.R
import com.vincelayte.kidshield.ui.MainActivity

object Notifications {
    private const val CHANNEL_PROTECTION = "protection"
    const val CHANNEL_PARENT = "parent"
    const val ID_PROTECTION = 1
    private const val ID_PARENT = 2

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROTECTION, context.getString(R.string.channel_protection), NotificationManager.IMPORTANCE_MIN)
                .apply { setShowBadge(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PARENT, context.getString(R.string.channel_parent), NotificationManager.IMPORTANCE_HIGH)
                .apply { setShowBadge(false) },
        )
    }

    /** Opens the PIN screen (FR-16 entry point). */
    fun openAppIntent(context: Context, requestCode: Int = 1, openAbout: Boolean = false): PendingIntent = PendingIntent.getActivity(
        context, requestCode,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_ABOUT, openAbout),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Minimal-importance "Protection active" notification (FR-11); tapping it opens the PIN screen. */
    fun protection(context: Context): Notification {
        ensureChannels(context)
        return Notification.Builder(context, CHANNEL_PROTECTION)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.notif_active))
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openAppIntent(context))
            .build()
    }

    /** Fallback for the secret code when Android blocks a background activity start. */
    fun showParentAccess(context: Context) {
        ensureChannels(context)
        val n = Notification.Builder(context, CHANNEL_PARENT)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_parent_access))
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setContentIntent(openAppIntent(context, 2))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(ID_PARENT, n)
    }

    fun cancelParentAccess(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_PARENT)
    }
}

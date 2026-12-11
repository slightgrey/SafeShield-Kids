package com.vincelayte.kidshield.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vincelayte.kidshield.ui.MainActivity
import com.vincelayte.kidshield.vpn.Notifications

/**
 * Dialing *#*#5437#*#* opens the PIN screen (FR-16). Android 10+ may block activity starts
 * from the background, so a "tap to open" notification is posted as well.
 */
class SecretCodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS || intent.data?.host != "5437") return
        Notifications.showParentAccess(context)
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        } catch (_: Exception) {
            // Background start blocked: the notification is the way in.
        }
    }

    private companion object {
        val ACTIONS = setOf("android.provider.Telephony.SECRET_CODE", "android.telephony.action.SECRET_CODE")
    }
}

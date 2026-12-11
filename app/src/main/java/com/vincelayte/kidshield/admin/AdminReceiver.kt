package com.vincelayte.kidshield.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.vincelayte.kidshield.R

/**
 * Device Admin (FR-13): while active, the app can't be uninstalled and AOSP greys out
 * "Force stop". Declares no policies (deprecated ones throw on targetSdk 29+).
 */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        DeviceOwner.applyIfOwner(context)
    }

    /** Text shown in the system's deactivate dialog (FR-14). It can't require a PIN. */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)

    companion object {
        fun component(context: Context) = ComponentName(context, AdminReceiver::class.java)
    }
}

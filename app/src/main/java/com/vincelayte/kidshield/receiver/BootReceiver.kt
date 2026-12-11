package com.vincelayte.kidshield.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vincelayte.kidshield.admin.DeviceOwner
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.FilterVpnService
import com.vincelayte.kidshield.worker.Jobs

/** Restarts protection after a reboot (FR-10) and after an app update (FR-24). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Prefs.init(context)
                if (!Prefs.setupComplete) return
                DeviceOwner.applyIfOwner(context)
                Jobs.scheduleAll(context)
                FilterVpnService.start(context)
            }
        }
    }
}

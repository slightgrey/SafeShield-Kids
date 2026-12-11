package com.vincelayte.kidshield

import android.app.Application
import com.vincelayte.kidshield.blocklist.BlocklistStore
import com.vincelayte.kidshield.data.Pause
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.Notifications
import com.vincelayte.kidshield.worker.Jobs

class KidShieldApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Pause.load(this)
        Notifications.ensureChannels(this)
        BlocklistStore.loadAsync(this)
        installCrashRestart()
    }

    /** On a crash, schedule a quick watchdog run so protection comes back in seconds (FR-12). */
    private fun installCrashRestart() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                if (Prefs.setupComplete) Jobs.restartSoon(this)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

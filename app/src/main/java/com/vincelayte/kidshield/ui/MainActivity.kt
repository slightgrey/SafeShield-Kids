package com.vincelayte.kidshield.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.vincelayte.kidshield.data.PinManager
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.Notifications

/**
 * Entry point for every way in (launcher, secret code, notification, VPN settings gear):
 * routes to setup or to the PIN screen → dashboard. Has no UI of its own.
 */
class MainActivity : Activity() {
    companion object {
        const val EXTRA_OPEN_ABOUT = "open_about"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.cancelParentAccess(this)
        val next: Class<*> = when {
            !Prefs.setupComplete -> SetupActivity::class.java
            intent.getBooleanExtra(EXTRA_OPEN_ABOUT, false) -> AboutActivity::class.java
            else -> DashboardActivity::class.java
        }
        val intent = if (PinManager.hasPin() && !Session.isUnlocked()) PinActivity.verifyIntent(this, next)
        else Intent(this, next)
        startActivity(intent)
        finish()
    }
}

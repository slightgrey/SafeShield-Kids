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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.cancelParentAccess(this)
        val next: Class<*> = if (Prefs.setupComplete) DashboardActivity::class.java else SetupActivity::class.java
        val intent = if (PinManager.hasPin() && !Session.isUnlocked()) PinActivity.verifyIntent(this, next)
        else Intent(this, next)
        startActivity(intent)
        finish()
    }
}

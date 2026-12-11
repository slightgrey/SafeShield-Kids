package com.vincelayte.kidshield.ui

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import com.vincelayte.kidshield.admin.DeviceOwner
import com.vincelayte.kidshield.admin.LauncherIcon
import com.vincelayte.kidshield.blocklist.BlocklistStore
import com.vincelayte.kidshield.data.Pause
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.data.Stats
import com.vincelayte.kidshield.vpn.FilterVpnService
import com.vincelayte.kidshield.vpn.PrivateDnsCheck
import com.vincelayte.kidshield.vpn.SelfTest
import com.vincelayte.kidshield.vpn.UpstreamProvider
import com.vincelayte.kidshield.vpn.VpnState
import java.util.Date

/** Parent dashboard (FR-19). */
class DashboardActivity : ParentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 3000) }
    }
    private var testResult: SelfTest.Result? = null
    private var testing = false

    override fun onResume() {
        super.onResume()
        handler.postDelayed(refresher, 3000)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    override fun render() {
        FilterVpnService.refreshState()
        setForm {
            title("KidShield")
            val running = VpnState.isRunning
            val paused = Pause.isPaused()
            when {
                running && paused -> status(false, "Paused — ${Pause.remainingMinutes()} min left")
                running -> status(true, "Protection active")
                else -> status(false, "Protection ${VpnState.status.label.lowercase()}" +
                    if (VpnState.detail.isNotEmpty()) " (${VpnState.detail})" else "")
            }
            if (!running) button("Start protection") { FilterVpnService.start(activity); render() }

            heading("Today")
            text("Blocked lookups today: ${Stats.blockedToday()}")

            heading("Blocklist")
            val updated = if (Prefs.listUpdatedAt > 0) DateFormat.getMediumDateFormat(activity).format(Date(Prefs.listUpdatedAt)) else "—"
            text("%,d domains · %s · updated %s".format(BlocklistStore.mainSize.takeIf { it > 0 } ?: Prefs.listCount, Prefs.listSource, updated))
            if (Prefs.lastUpdateResult.isNotEmpty()) text("Last online update: ${Prefs.lastUpdateResult}", Form.MUTED, 13f)
            text("DNS: ${UpstreamProvider.byKey(Prefs.upstream).label}", Form.MUTED, 13f)
            if (VpnState.networkFallback) {
                text("⚠ This network blocks the family DNS — using the network's own DNS. The blocklist still applies.", Form.BAD, 13f)
            }

            heading("Tamper protection")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && running) {
                status(VpnState.alwaysOn == true, "Always-on VPN")
                if (VpnState.lockdown == true) {
                    status(false, "\"Block connections without VPN\" is ON — it blocks the internet. " +
                        "Settings → VPN → KidShield gear → turn it off.")
                }
            }
            status(DeviceOwner.isAdminActive(activity), "Device admin")
            if (DeviceOwner.isDeviceOwner(activity)) status(true, "Device Owner (maximum lock)")
            status(LauncherIcon.isHidden(activity), if (LauncherIcon.isHidden(activity)) "Icon hidden" else "Icon visible")
            PrivateDnsCheck.strictHostname(activity)?.let {
                status(false, "Private DNS is set to \"$it\" — set it to Off, or filtering may be bypassed")
            }

            heading("Self-test")
            button(if (testing) "Testing…" else "Run self-test", enabled = !testing) { runTest() }
            testResult?.lines?.forEach { text(it, if (it.startsWith("✔")) Form.GOOD else Form.BAD) }

            heading("")
            button("Settings") { open(SettingsActivity::class.java) }
            button("Run setup again") { Prefs.setupStep = 0; open(SetupActivity::class.java) }
            button("Lock") { Session.lock(); finishAffinity() }
        }
    }

    private fun runTest() {
        testing = true
        render()
        runAsync({ SelfTest.run() }) { testing = false; testResult = it; render() }
    }
}

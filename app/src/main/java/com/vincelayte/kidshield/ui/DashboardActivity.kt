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
import com.vincelayte.kidshield.update.AppUpdater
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
        override fun run() {
            // Only redraw when something shown has changed: a redraw resets presses and costs a layout pass.
            FilterVpnService.refreshState()
            if (stateKey() != shownKey) render()
            handler.postDelayed(this, 3000)
        }
    }
    private var shownKey: String? = null
    private var testResult: SelfTest.Result? = null
    private var testing = false

    override fun onResume() {
        super.onResume()
        handler.postDelayed(refresher, 3000)
        if (Session.isUnlocked() && AppUpdater.checkDue()) runAsync({ AppUpdater.check() }) { render() }
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    /** Everything the dashboard shows that can change on its own (not through a tap on this screen). */
    private fun stateKey(): String = listOf(
        VpnState.isRunning, VpnState.status, VpnState.detail, VpnState.alwaysOn, VpnState.lockdown, VpnState.networkFallback,
        Pause.isPaused(), Pause.remainingMinutes(), Stats.blockedToday(), Stats.adsBlockedToday(),
        Prefs.adBlock, Prefs.upstream, Prefs.youtubeRestricted, Prefs.listCount, Prefs.adCount, Prefs.listUpdatedAt, Prefs.adUpdatedAt, Prefs.lastUpdateResult,
        BlocklistStore.mainSize, BlocklistStore.adsSize, AppUpdater.knownUpdate(),
        DeviceOwner.isAdminActive(this), DeviceOwner.isDeviceOwner(this), LauncherIcon.isHidden(this),
        PrivateDnsCheck.strictHostname(this),
    ).joinToString("|")

    override fun render() {
        FilterVpnService.refreshState()
        shownKey = stateKey()
        setForm {
            val running = VpnState.isRunning
            val paused = Pause.isPaused()
            val state = when {
                running && paused -> Tone.WARN to "Paused · ${Pause.remainingMinutes()} min left"
                running -> Tone.OK to "Protection active"
                else -> Tone.BAD to "Protection ${VpnState.status.label.lowercase()}"
            }
            header("SafeShield Kids", subtitle = "Parent dashboard", status = state)

            if (!running) card(Tone.BAD) {
                heading("Protection is off")
                if (VpnState.detail.isNotEmpty()) text(VpnState.detail)
                button("Start protection", style = ButtonStyle.PRIMARY) { FilterVpnService.start(activity); render() }
            }
            AppUpdater.knownUpdate()?.let { v ->
                card(Tone.OK) {
                    heading("SafeShield Kids $v is available")
                    button("Open About & updates", style = ButtonStyle.PRIMARY) { open(AboutActivity::class.java) }
                }
            }

            stats(
                "%,d".format(Stats.blockedToday()) to "Sites blocked today",
                (if (Prefs.adBlock) "%,d".format(Stats.adsBlockedToday()) else "Off") to "Ads blocked today",
            )

            section("Filter")
            card {
                val updated = if (Prefs.listUpdatedAt > 0) DateFormat.getMediumDateFormat(activity).format(Date(Prefs.listUpdatedAt)) else "—"
                heading("Adult-site blocklist")
                text("%,d domains · updated %s".format(BlocklistStore.mainSize.takeIf { it > 0 } ?: Prefs.listCount, updated))
                if (Prefs.lastUpdateResult.isNotEmpty()) note("Last online update: ${Prefs.lastUpdateResult}")
                heading("Ad blocking")
                if (Prefs.adBlock) {
                    val adDate = if (Prefs.adUpdatedAt > 0) DateFormat.getMediumDateFormat(activity).format(Date(Prefs.adUpdatedAt)) else "—"
                    text("On · %,d domains · updated %s".format(BlocklistStore.adsSize.takeIf { it > 0 } ?: Prefs.adCount, adDate))
                } else {
                    text("Off — turn it on in Settings")
                }
                heading("YouTube Restricted Mode")
                text(if (Prefs.youtubeRestricted) "On · comments are hidden" else "Off")
                heading("DNS")
                text(UpstreamProvider.byKey(Prefs.upstream).label)
                if (VpnState.networkFallback) {
                    alert("This network blocks the chosen DNS, so the network's own DNS is used. The blocklist still applies.",
                        Tone.WARN)
                }
            }

            section("Tamper protection")
            card {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && running) {
                    status(VpnState.alwaysOn == true, "Always-on VPN")
                    if (VpnState.lockdown == true) {
                        status(false, "\"Block connections without VPN\" is ON — it blocks the internet. " +
                            "Settings → VPN → SafeShield Kids gear → turn it off.")
                    }
                }
                status(DeviceOwner.isAdminActive(activity), "Device admin")
                if (DeviceOwner.isDeviceOwner(activity)) status(true, "Device Owner (maximum lock)")
                val hidden = LauncherIcon.isHidden(activity)
                status(if (hidden) Tone.OK else Tone.WARN, if (hidden) "App icon hidden" else "App icon visible")
                PrivateDnsCheck.strictHostname(activity)?.let {
                    status(false, "Private DNS is set to \"$it\" — set it to Off, or filtering may be bypassed")
                }
            }

            section("Self-test")
            card {
                text("Checks that a test site is blocked, normal sites work, and SafeSearch is on.")
                testResult?.lines?.forEach { status(it.startsWith("✔"), it.drop(1).trim()) }
                button(if (testing) "Testing…" else "Run self-test", enabled = !testing) { runTest() }
            }

            section("Manage")
            row(
                "Settings" to { open(SettingsActivity::class.java) },
                "About & updates" to { open(AboutActivity::class.java) },
                styles = listOf(ButtonStyle.PRIMARY, ButtonStyle.TONAL),
            )
            row(
                "Run setup again" to { Prefs.setupStep = 0; open(SetupActivity::class.java) },
                "Lock" to { Session.lock(); finishAffinity() },
                styles = listOf(ButtonStyle.TEXT, ButtonStyle.TEXT),
            )
        }
    }

    private fun runTest() {
        testing = true
        render()
        runAsync({ SelfTest.run() }) { testing = false; testResult = it; render() }
    }
}

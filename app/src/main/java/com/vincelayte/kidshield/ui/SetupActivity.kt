package com.vincelayte.kidshield.ui

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.vincelayte.kidshield.admin.AdminReceiver
import com.vincelayte.kidshield.admin.DeviceOwner
import com.vincelayte.kidshield.admin.LauncherIcon
import com.vincelayte.kidshield.blocklist.BlocklistStore
import com.vincelayte.kidshield.data.Device
import com.vincelayte.kidshield.data.PinManager
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.FilterVpnService
import com.vincelayte.kidshield.vpn.PrivateDnsCheck
import com.vincelayte.kidshield.vpn.SelfTest
import com.vincelayte.kidshield.vpn.VpnState
import com.vincelayte.kidshield.worker.Jobs

/** First-run setup wizard (FR-18), 8 steps. Progress is saved so it can be resumed. */
class SetupActivity : ParentActivity() {
    private companion object {
        const val REQ_PIN = 1
        const val REQ_VPN = 2
        const val REQ_ADMIN = 3
        const val REQ_NOTIF = 4
        const val STEPS = 8
    }

    private var testResult: SelfTest.Result? = null
    private var testing = false

    private var step: Int
        get() = Prefs.setupStep.coerceIn(0, STEPS - 1)
        set(v) { Prefs.setupStep = v.coerceIn(0, STEPS - 1) }

    override fun render() {
        FilterVpnService.refreshState()
        setForm {
            header("Set up SafeShield Kids", subtitle = "Step ${step + 1} of $STEPS", progress = step to STEPS)
            navNext = true
            card {
                when (step) {
                    0 -> stepPin()
                    1 -> stepVpn()
                    2 -> stepNotifications()
                    3 -> stepAdmin()
                    4 -> stepAlwaysOn()
                    5 -> stepBattery()
                    6 -> stepLoopholes()
                    7 -> stepTest()
                }
            }
            val buttons = mutableListOf<Pair<String, () -> Unit>>()
            val styles = mutableListOf<ButtonStyle>()
            if (step > 0) { buttons += "Back" to { step -= 1; render() }; styles += ButtonStyle.TONAL }
            if (step < STEPS - 1 && navNext) { buttons += "Next" to { step += 1; render() }; styles += ButtonStyle.PRIMARY }
            if (buttons.isNotEmpty()) row(*buttons.toTypedArray(), styles = styles)
        }
    }

    /** Whether the current step lets the parent move on; the Back/Next row is drawn under the card. */
    private var navNext = true

    @Suppress("UnusedReceiverParameter")
    private fun Form.nav(nextEnabled: Boolean = true) {
        navNext = nextEnabled
    }

    private fun Form.stepPin() {
        title("Create a parent PIN")
        text("The PIN protects SafeShield Kids' settings. Your child must not know it.")
        if (PinManager.hasPin()) {
            status(true, "PIN is set")
            button("Change PIN") { startActivityForResult(PinActivity.changeIntent(activity), REQ_PIN) }
        } else {
            button("Create PIN", style = ButtonStyle.PRIMARY) { startActivityForResult(PinActivity.createIntent(activity), REQ_PIN) }
        }
        nav(PinManager.hasPin())
    }

    private fun Form.stepVpn() {
        title("Allow the filter")
        text("SafeShield Kids filters adult sites with an on-phone VPN. Only website name lookups pass through it — " +
            "nothing leaves the phone except normal DNS queries to a family-safe resolver.")
        val granted = VpnService.prepare(activity) == null
        status(granted, if (granted) "VPN permission granted" else "VPN permission needed")
        if (granted) {
            status(VpnState.isRunning, "Protection " + VpnState.status.label.lowercase())
            if (!VpnState.isRunning) button("Start protection", style = ButtonStyle.PRIMARY) { FilterVpnService.start(activity); render() }
        } else {
            button("Allow VPN", style = ButtonStyle.PRIMARY) { requestVpn() }
        }
        nav(granted)
    }

    private fun requestVpn() {
        val intent = VpnService.prepare(this)
        if (intent == null) { FilterVpnService.start(this); render() } else startActivityForResult(intent, REQ_VPN)
    }

    private fun Form.stepNotifications() {
        title("Allow notifications")
        text("SafeShield Kids shows a silent \"Protection active\" notification. Tapping it is one of the ways to reopen " +
            "SafeShield Kids once its icon is hidden.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ok = activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            status(ok, if (ok) "Notifications allowed" else "Notifications not allowed")
            if (!ok) button("Allow notifications", style = ButtonStyle.PRIMARY) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        } else {
            status(true, "Nothing to do on this Android version")
        }
        nav()
    }

    private fun Form.stepAdmin() {
        title("Protect against uninstall")
        text("As a device admin, SafeShield Kids can't be uninstalled or force-stopped until a parent deactivates it.")
        val ok = DeviceOwner.isAdminActive(activity)
        status(ok, if (ok) "Device admin active" else "Device admin not active")
        if (!ok) button("Activate device admin", style = ButtonStyle.PRIMARY) {
            startActivityForResult(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.component(activity))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Stops SafeShield Kids from being uninstalled without the parent."),
                REQ_ADMIN,
            )
        }
        if (Device.isXiaomi) {
            heading("Xiaomi / Redmi / POCO: lock Settings")
            text("HyperOS still lets anyone tap \"Force stop\", which switches protection off until SafeShield Kids is " +
                "reopened. Use App lock to protect Settings with a password your child doesn't know:\n" +
                "Security → App lock → turn on for Settings and Security.")
            button("Open Security app") {
                val i = packageManager.getLaunchIntentForPackage("com.miui.securitycenter")
                if (i != null) startActivity(i) else openSettings(Settings.ACTION_SETTINGS)
            }
        }
        nav()
    }

    private fun Form.stepAlwaysOn() {
        title("Turn on Always-on VPN")
        text("In the screen that opens, tap the gear next to SafeShield Kids and:\n" +
            "  • turn ON \"Always-on VPN\"\n" +
            "  • leave OFF \"Block connections without VPN\"\n\n" +
            "Always-on keeps protection running after reboots. \"Block connections without VPN\" must stay " +
            "off: SafeShield Kids only filters website lookups, so that option would cut off the whole internet.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            status(VpnState.alwaysOn == true, "Always-on VPN is on")
            status(VpnState.lockdown != true,
                if (VpnState.lockdown == true) "\"Block connections without VPN\" is ON — turn it off, it blocks the internet"
                else "\"Block connections without VPN\" is off")
        }
        button("Open VPN settings", style = ButtonStyle.PRIMARY) { openSettings(Settings.ACTION_VPN_SETTINGS) }
        nav()
    }

    private fun Form.stepBattery() {
        title("Keep SafeShield Kids running")
        val ok = hasUnrestrictedBattery()
        text("Battery saving can stop the filter. SafeShield Kids needs unrestricted battery use (\"Allow background usage\" ON).")
        status(ok, if (ok) "Battery use is unrestricted" else "Battery use is restricted")
        button(if (ok) "Check battery settings" else "Allow background usage", style = ButtonStyle.PRIMARY) { openBatterySettings() }
        note("Once device admin is active (step 4), Android keeps this ON and greys it out.")
        if (Device.isXiaomi) {
            heading("Xiaomi / Redmi / POCO")
            text("1. Autostart: turn SafeShield Kids ON.\n" +
                "2. App info: turn \"Pause app activity if unused\" OFF.\n" +
                "3. Older MIUI only: App info → Battery saver → \"No restrictions\".")
            button("Open Autostart") { openMiuiAutostart() }
            button("Open app info") {
                openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))
            }
        }
        nav()
    }

    /**
     * Unrestricted = on the battery-optimisation allowlist, or (as Android's own App battery usage
     * page shows it) an active device admin whose background use isn't restricted.
     */
    private fun hasUnrestrictedBattery(): Boolean {
        if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return true
        val restricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            getSystemService(android.app.ActivityManager::class.java).isBackgroundRestricted
        return DeviceOwner.isAdminActive(this) && !restricted
    }

    /**
     * Android's per-app "App battery usage" page (Allow background usage). On HyperOS the standard
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS intent opens a usage-only page with just Force stop and
     * Uninstall, so it is only the fallback there; elsewhere it shows the one-tap system dialog.
     */
    private fun openBatterySettings() {
        val pkg = Uri.parse("package:$packageName")
        val detail = Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", pkg)
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        val order = if (Device.isXiaomi || hasUnrestrictedBattery()) listOf(detail, request) else listOf(request, detail)
        for (i in order) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
        openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
    }

    private fun Form.stepLoopholes() {
        title("Close browser loopholes")
        text("Chrome: ⋮ → Settings → Privacy and security → Use secure DNS → turn it OFF.\n" +
            "(Firefox: Settings → Privacy & Security → DNS over HTTPS → Off.)")
        heading("Private DNS")
        val strict = PrivateDnsCheck.strictHostname(activity)
        status(strict == null, if (strict == null) "Private DNS is Off or Automatic" else "Private DNS is set to $strict — set it to Off")
        note("Settings → Network & internet (or Connection & sharing) → Private DNS → Off.")
        button("Open network settings") { openSettings(Settings.ACTION_WIRELESS_SETTINGS) }
        nav()
    }

    private fun Form.stepTest() {
        title("Test and finish")
        note("The self-test checks that a test site is blocked, normal sites work, and Google SafeSearch is on.")
        button(if (testing) "Testing…" else "Run self-test", enabled = !testing, style = if (testResult == null) ButtonStyle.PRIMARY else ButtonStyle.TONAL) { runTest() }
        testResult?.let { r ->
            r.lines.forEach { status(it.startsWith("✔"), it.drop(1).trim()) }
            heading("Optional: block ads")
            text("Blocks ads in many games and apps. It can't block YouTube ads, and \"watch an ad for a reward\" " +
                "buttons in games stop working. You can change this later in Settings.")
            status(Prefs.adBlock, if (Prefs.adBlock) "Ad blocking is on" else "Ad blocking is off")
            button(if (Prefs.adBlock) "Turn ad blocking off" else "Turn ad blocking on") {
                val on = !Prefs.adBlock
                runAsync({ BlocklistStore.setAdBlock(applicationContext, on) }) {
                    FilterVpnService.reload(this@SetupActivity)
                    render()
                }
            }
            heading("How to reopen SafeShield Kids later")
            text("• Dial *#*#5437#*#* in the phone app\n" +
                "• Settings → VPN → tap the gear next to SafeShield Kids\n" +
                "• Tap the \"Protection active\" notification")
            if (r.passed) {
                button("Finish and hide the icon", style = ButtonStyle.PRIMARY) { finishSetup(hide = true) }
                button("Finish (keep the icon)") { finishSetup(hide = false) }
            } else {
                alert("Fix the failed items above, then run the test again. If you finish now, the icon stays visible.")
                button("Finish anyway") { finishSetup(hide = false) }
            }
        }
        nav()
    }

    private fun runTest() {
        testing = true
        render()
        runAsync({ SelfTest.run() }) {
            testing = false
            testResult = it
            render()
        }
    }

    private fun finishSetup(hide: Boolean) {
        Prefs.setupComplete = true
        Jobs.scheduleAll(this)
        DeviceOwner.applyIfOwner(this)
        if (hide) LauncherIcon.setHidden(this, true)
        open(DashboardActivity::class.java)
        finish()
    }

    private fun openSettings(action: String, data: Uri? = null) {
        try {
            startActivity(Intent(action).apply { if (data != null) setData(data) })
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openMiuiAutostart() {
        val intents = listOf(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        )
        for (i in intents) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
        openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    }

    @Deprecated("Framework Activity result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN && resultCode == RESULT_OK) FilterVpnService.start(this)
        if (requestCode == REQ_PIN && resultCode == RESULT_OK && step == 0) step = 1
        // render() runs from onResume
    }
}

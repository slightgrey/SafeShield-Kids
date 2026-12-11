package com.vincelayte.kidshield.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import com.vincelayte.kidshield.admin.DeviceOwner
import com.vincelayte.kidshield.admin.LauncherIcon
import com.vincelayte.kidshield.blocklist.BlocklistStore
import com.vincelayte.kidshield.blocklist.DomainSet
import com.vincelayte.kidshield.data.Pause
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.FilterVpnService
import com.vincelayte.kidshield.vpn.UpstreamProvider
import com.vincelayte.kidshield.worker.Jobs

/** Parent settings (FR-20). */
class SettingsActivity : ParentActivity() {
    override fun render() {
        setForm {
            title("Settings")

            heading("Pause protection")
            text("The filter stays connected but lets everything through. Pausing ends by itself, or on restart.", Form.MUTED, 13f)
            if (Pause.isPaused()) status(false, "Paused — ${Pause.remainingMinutes()} min left")
            row(
                "15 min" to { pause(15) },
                "1 hour" to { pause(60) },
                "Resume" to { Pause.stop(); FilterVpnService.reload(activity); say("Protection resumed."); render() },
            )

            heading("Always block")
            text("One site per line, e.g. example.com (its subdomains are blocked too).", Form.MUTED, 13f)
            val block = edit("example.com", Prefs.customBlock, multiline = true)
            button("Save block list") { saveList(block.text.toString(), allow = false) }

            heading("Always allow")
            text("Sites here are never blocked, even if they are on the blocklist.", Form.MUTED, 13f)
            val allow = edit("example.org", Prefs.allowList, multiline = true)
            button("Save allow list") { saveList(allow.text.toString(), allow = true) }

            heading("Family DNS")
            val group = RadioGroup(activity)
            UpstreamProvider.entries.forEachIndexed { i, p ->
                group.addView(RadioButton(activity).apply {
                    id = 100 + i; text = p.label; isChecked = Prefs.upstream == p.key
                })
            }
            group.setOnCheckedChangeListener { _, id ->
                Prefs.upstream = UpstreamProvider.entries[id - 100].key
                say("DNS set to ${UpstreamProvider.entries[id - 100].label}.")
            }
            root.addView(group)

            heading("Blocklist updates")
            text("Checked weekly. HTTPS only. A download that is broken or much smaller than the current list is ignored.",
                Form.MUTED, 13f)
            val url = edit("https://…", Prefs.updateUrl)
            row(
                "Save URL" to {
                    val u = url.text.toString().trim()
                    if (!u.startsWith("https://")) say("The URL must start with https://")
                    else { Prefs.updateUrl = u; say("Update URL saved.") }
                },
                "Update now" to { Jobs.updateNow(activity); say("Update started — check the dashboard in a minute.") },
            )
            if (Prefs.lastUpdateResult.isNotEmpty()) text("Last: ${Prefs.lastUpdateResult}", Form.MUTED, 13f)

            heading("App icon")
            val hidden = LauncherIcon.isHidden(activity)
            button(if (hidden) "Show the icon" else "Hide the icon") {
                LauncherIcon.setHidden(activity, !hidden)
                say(if (hidden) "Icon shown." else "Icon hidden. Reopen with *#*#5437#*#*, the notification, or Settings → VPN → gear.")
                render()
            }

            heading("PIN")
            button("Change PIN") { startActivity(PinActivity.changeIntent(activity)) }

            heading("Remove KidShield")
            text("Turns off all protection and lets you uninstall the app.", Form.MUTED, 13f)
            button("Remove KidShield…") { confirmRemove() }
        }
    }

    private fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun pause(minutes: Int) {
        Pause.start(this, minutes)
        FilterVpnService.reload(this)
        say("Paused for $minutes minutes.")
        render()
    }

    private fun saveList(text: String, allow: Boolean) {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val valid = lines.mapNotNull { DomainSet.normalizeLine(it) }.distinct()
        val cleaned = valid.joinToString("\n")
        if (allow) Prefs.allowList = cleaned else Prefs.customBlock = cleaned
        BlocklistStore.rebuild()
        FilterVpnService.reload(this)
        val skipped = lines.size - valid.size
        say("Saved ${valid.size} site(s)." + if (skipped > 0) " Ignored $skipped line(s) that aren't valid domains." else "")
    }

    private fun confirmRemove() {
        AlertDialog.Builder(this)
            .setTitle("Remove KidShield?")
            .setMessage("This turns off filtering, removes device admin" +
                (if (DeviceOwner.isDeviceOwner(this)) " and Device Owner (re-adding it needs ADB)" else "") +
                ", and opens the uninstall screen.")
            .setPositiveButton("Remove") { _, _ -> remove() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun remove() {
        Prefs.setupComplete = false
        Prefs.setupStep = 0
        Jobs.cancelAll(this)
        LauncherIcon.setHidden(this, false)
        DeviceOwner.releaseAll(this)
        FilterVpnService.stop(this)
        // Admin removal is asynchronous; give it a moment before opening the uninstall dialog.
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }, 1500)
    }
}

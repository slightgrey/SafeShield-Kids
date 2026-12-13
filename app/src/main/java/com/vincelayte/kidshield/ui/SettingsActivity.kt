package com.vincelayte.kidshield.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
            header("Settings", subtitle = "Changes apply right away", onBack = { finish() })

            section("Filtering")
            card {
                heading("Pause protection")
                note("The filter stays connected but lets everything through. Pausing ends by itself, or on restart.")
                if (Pause.isPaused()) status(Tone.WARN, "Paused — ${Pause.remainingMinutes()} min left")
                row(
                    "15 min" to { pause(15) },
                    "1 hour" to { pause(60) },
                    "Resume" to { Pause.stop(); FilterVpnService.reload(activity); say("Protection resumed."); render() },
                    styles = listOf(ButtonStyle.TONAL, ButtonStyle.TONAL, ButtonStyle.PRIMARY),
                )
            }

            card {
                heading("Block ads in apps and games")
                status(if (Prefs.adBlock) Tone.OK else Tone.WARN, if (Prefs.adBlock) "Ad blocking is on" else "Ad blocking is off")
                text("Blocks known ad and tracking servers (about %,d domains): banner and video ads in many games and apps, and ads on websites."
                    .format(BlocklistStore.storedAdCount().takeIf { it > 0 } ?: 100_000))
                note("Can't block YouTube ads (they come from the same servers as the videos). " +
                    "Rewarded ads in games (\"watch an ad for a reward\") will stop giving rewards, and sponsored links in Google search may not open. " +
                    "If an app breaks, add its site to Always allow.")
                button(if (Prefs.adBlock) "Turn ad blocking off" else "Turn ad blocking on",
                    style = if (Prefs.adBlock) ButtonStyle.TONAL else ButtonStyle.PRIMARY) { toggleAds(!Prefs.adBlock) }
            }

            card {
                val restricted = Prefs.youtubeRestricted
                val dns = UpstreamProvider.byKey(Prefs.upstream)
                heading("YouTube Restricted Mode")
                status(if (restricted) Tone.OK else Tone.WARN, if (restricted) "Restricted Mode is on" else "Restricted Mode is off")
                note("Hides YouTube videos that may be unsuitable for children. It also hides all comments. " +
                    "Turn it off to see comments. Search engines keep SafeSearch either way.")
                if (!restricted && dns.restrictsYouTube) {
                    alert("${dns.label} restricts YouTube by itself, so comments stay hidden. Choose another DNS below.", Tone.WARN)
                }
                button(if (restricted) "Turn Restricted Mode off" else "Turn Restricted Mode on",
                    style = if (restricted) ButtonStyle.TONAL else ButtonStyle.PRIMARY) { setYouTubeRestricted(!restricted) }
            }

            card {
                heading("Always block")
                note("One site per line, e.g. example.com (its subdomains are blocked too).")
                val block = edit("example.com", Prefs.customBlock, multiline = true)
                button("Save block list") { saveList(block.text.toString(), allow = false) }
            }

            card {
                heading("Always allow")
                note("Sites here are never blocked, even if they are on a blocklist.")
                val allow = edit("example.org", Prefs.allowList, multiline = true)
                button("Save allow list") { saveList(allow.text.toString(), allow = true) }
            }

            card {
                heading("DNS")
                note("Where lookups go after SafeShield Kids' own check. The family services also block adult sites, " +
                    "as a second filter. With a normal DNS or Off, only SafeShield Kids' blocklist and SafeSearch apply.")
                val providers = UpstreamProvider.entries
                choice(providers.map { it.label }, providers.indexOfFirst { it.key == Prefs.upstream }) { i ->
                    Prefs.upstream = providers[i].key
                    FilterVpnService.reload(activity)
                    say(if (providers[i] == UpstreamProvider.NETWORK) "The network's own DNS is used now." else "DNS set to ${providers[i].label}.")
                    render()
                }
            }

            section("Updates")
            card {
                heading("Blocklist updates")
                note("Checked weekly. HTTPS only. A download that is broken or much smaller than the current list is ignored.")
                val url = edit("https://…", Prefs.updateUrl)
                row(
                    "Save URL" to {
                        val u = url.text.toString().trim()
                        if (!u.startsWith("https://")) say("The URL must start with https://")
                        else { Prefs.updateUrl = u; say("Update URL saved.") }
                    },
                    "Update now" to { Jobs.updateNow(activity); say("Update started — check the dashboard in a minute.") },
                    styles = listOf(ButtonStyle.TONAL, ButtonStyle.PRIMARY),
                )
                if (Prefs.lastUpdateResult.isNotEmpty()) note("Last: ${Prefs.lastUpdateResult}")
            }

            section("Access")
            card {
                heading("App icon")
                val hidden = LauncherIcon.isHidden(activity)
                status(if (hidden) Tone.OK else Tone.WARN, if (hidden) "Icon hidden" else "Icon visible")
                note("Reopen SafeShield Kids any time: dial *#*#5437#*#*, tap the notification, or Settings → VPN → gear.")
                button(if (hidden) "Show the icon" else "Hide the icon") {
                    LauncherIcon.setHidden(activity, !hidden)
                    say(if (hidden) "Icon shown." else "Icon hidden. Reopen with *#*#5437#*#*, the notification, or Settings → VPN → gear.")
                    render()
                }
                heading("Parent PIN")
                button("Change PIN") { startActivity(PinActivity.changeIntent(activity)) }
            }

            section("Danger zone")
            card {
                heading("Remove SafeShield Kids")
                note("Turns off all protection and lets you uninstall the app.")
                button("Remove SafeShield Kids…", style = ButtonStyle.DANGER) { confirmRemove() }
            }
        }
    }

    private fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun pause(minutes: Int) {
        Pause.start(this, minutes)
        FilterVpnService.reload(this)
        say("Paused for $minutes minutes.")
        render()
    }

    private var adBusy = false

    private fun toggleAds(on: Boolean) {
        if (adBusy) return
        adBusy = true
        runAsync({ BlocklistStore.setAdBlock(applicationContext, on); BlocklistStore.adsSize }) { size ->
            adBusy = false
            FilterVpnService.reload(this)
            say(if (on) "Ad blocking on (%,d domains).".format(size) else "Ad blocking off.")
            render()
        }
    }

    private fun setYouTubeRestricted(on: Boolean) {
        Prefs.youtubeRestricted = on
        BlocklistStore.rebuild()
        FilterVpnService.reload(this)
        say("Restricted Mode ${if (on) "on" else "off"}. Close YouTube completely and open it again.")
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
            .setTitle("Remove SafeShield Kids?")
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

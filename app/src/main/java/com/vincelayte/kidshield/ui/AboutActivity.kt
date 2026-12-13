package com.vincelayte.kidshield.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.update.AppUpdater

/** Version, in-app updates from GitHub releases, and credits. PIN-protected like every parent screen. */
class AboutActivity : ParentActivity() {
    private var checking = false
    private var installing = false
    private var progress = -1
    private var available: AppUpdater.Release? = null

    override fun render() {
        if (available == null) {
            available = AppUpdater.lastRelease?.takeIf { AppUpdater.isNewer(it.version, AppUpdater.currentVersion) }
        }
        setForm {
            header("About", subtitle = "SafeShield Kids ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}", onBack = { finish() })

            section("Updates")
            val release = available
            if (release != null) {
                card(Tone.OK) {
                    heading("Version ${release.version} is available")
                    if (release.notes.isNotEmpty()) text(release.notes)
                    note("Downloaded from GitHub and checked against its published SHA-256 checksum. " +
                        "Android asks you to confirm, and keeps your PIN and settings.")
                    val label = when {
                        installing && progress in 0..99 -> "Downloading… $progress%"
                        installing -> "Installing…"
                        else -> "Download and install ${release.version}"
                    }
                    button(label, enabled = !installing && !checking, style = ButtonStyle.PRIMARY) { install(release) }
                }
            }
            card {
                if (release == null) {
                    val known = AppUpdater.knownUpdate()
                    if (known != null) status(Tone.OK, "Version $known is available — tap Check for updates")
                    else status(Tone.OK, "You have version ${BuildConfig.VERSION_NAME}")
                }
                if (Prefs.appUpdateResult.isNotEmpty()) note("Last check: ${Prefs.appUpdateResult}")
                if (!AppUpdater.canInstall(activity)) {
                    note("To install updates from here, allow \"Install unknown apps\" for SafeShield Kids. " +
                        "You'll be taken there when you install.")
                }
                row(
                    (if (checking) "Checking…" else "Check for updates") to { if (!checking && !installing) check() },
                    "All releases" to { openUrl(AppUpdater.RELEASES_PAGE) },
                    styles = listOf(ButtonStyle.PRIMARY, ButtonStyle.TONAL),
                )
            }

            section("Credits")
            card {
                heading("Made by Vincent Layte")
                text("android.vincelayte.me")
                heading("Adult-site blocklist")
                text("StevenBlack/hosts porn-only list (MIT) and OISD NSFW (GPL-3.0, oisd.nl).")
                heading("Ad list (optional)")
                text("StevenBlack/hosts unified hosts (MIT) and OISD small (GPL-3.0).")
                heading("DNS")
                text("Cloudflare for Families, CleanBrowsing Family, AdGuard Family, Google and Cloudflare DNS. " +
                    "SafeSearch uses Google's and YouTube's own restricted-mode addresses.")
                note("Thanks to everyone who maintains these lists — they do the hard part.")
                row(
                    "Source code" to { openUrl("https://github.com/slightgrey/SafeShield-Kids") },
                    "Website" to { openUrl("https://android.vincelayte.me/app/kidshield/") },
                )
            }

            section("License")
            card {
                text("SafeShield Kids is free and open source under the MIT License.")
                note("The bundled lists keep their own licenses; see NOTICE.txt in the app and the source code.")
            }
        }
    }

    private fun check() {
        checking = true
        render()
        runAsync({ AppUpdater.check() }) { result ->
            checking = false
            available = (result as? AppUpdater.Check.Available)?.release
            when (result) {
                is AppUpdater.Check.Available -> say("Version ${result.release.version} is available.")
                is AppUpdater.Check.UpToDate -> say("SafeShield Kids is up to date.")
                is AppUpdater.Check.Failed -> say("Couldn't check: ${result.message}")
            }
            render()
        }
    }

    private fun install(release: AppUpdater.Release) {
        if (!AppUpdater.canInstall(this)) {
            say("Allow \"Install unknown apps\" for SafeShield Kids, then come back and tap install again.")
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            return
        }
        installing = true
        progress = 0
        render()
        val app = applicationContext
        runAsync({
            try {
                val apk = AppUpdater.download(app, release) { pct ->
                    runOnUiThread { if (pct / 10 != progress / 10 || pct == 100) { progress = pct; render() } }
                }
                progress = 100
                AppUpdater.install(app, apk)
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
        }) { error ->
            installing = false
            progress = -1
            if (error != null) {
                Prefs.appUpdateResult = AppUpdater.stamp("Update failed: $error")
                say("Update failed: $error")
            }
            render()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            say(url)
        }
    }

    private fun say(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

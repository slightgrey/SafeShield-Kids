package com.vincelayte.kidshield.data

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** App-private settings (MODE_PRIVATE; the PIN is stored only as a salted hash). */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (!::sp.isInitialized) {
            sp = context.applicationContext.getSharedPreferences("kidshield", Context.MODE_PRIVATE)
            // 1.2.0: the GitHub repo was renamed KidShield → SafeShield-Kids (GitHub redirects, but use the new URL).
            if (sp.getString("update_url", null) == OLD_DEFAULT_UPDATE_URL) updateUrl = DEFAULT_UPDATE_URL
        }
    }

    private const val OLD_DEFAULT_UPDATE_URL = "https://github.com/slightgrey/KidShield/releases/latest/download/blocklist.txt"

    // Setup / UI
    var setupComplete by bool("setup_complete", false)
    var setupStep by int("setup_step", 0)
    var iconHidden by bool("icon_hidden", false)

    // Filtering
    var upstream by string("upstream", "cloudflare")
    /** Sends YouTube to its Restricted Mode address, which also hides comments. */
    var youtubeRestricted by bool("youtube_restricted", true)
    var customBlock by string("custom_block", "")
    var allowList by string("allow_list", "")
    var pauseUntilElapsed by long("pause_until", 0L)
    var pauseBoot by int("pause_boot", -1)

    // Blocklist
    const val DEFAULT_UPDATE_URL = "https://github.com/slightgrey/SafeShield-Kids/releases/latest/download/blocklist.txt"
    var updateUrl by string("update_url", DEFAULT_UPDATE_URL)
    var listSource by string("list_source", "bundled")
    var listCount by int("list_count", 0)
    var listUpdatedAt by long("list_updated", 0L)
    var listBundledVersion by int("list_bundled_version", 0)
    var lastUpdateResult by string("last_update_result", "")

    // Ad blocking (optional, off by default): a second list, adblock.txt next to blocklist.txt.
    var adBlock by bool("ad_block", false)
    var adSource by string("ad_source", "bundled")
    var adCount by int("ad_count", 0)
    var adUpdatedAt by long("ad_updated", 0L)
    var adBundledVersion by int("ad_bundled_version", 0)

    // App updates (GitHub releases)
    var appUpdateCheckedAt by long("app_update_checked", 0L)
    var appUpdateLatest by string("app_update_latest", "")
    var appUpdateResult by string("app_update_result", "")
    var appUpdateNotified by string("app_update_notified", "")

    // Stats (FR-19): only a daily count, never domains.
    var blockedDay by string("blocked_day", "")
    var blockedCount by int("blocked_count", 0)
    var adsBlockedCount by int("ads_blocked_count", 0)

    // PIN (FR-21/22)
    var pinHash by string("pin_hash", "")
    var pinSalt by string("pin_salt", "")
    var pinIterations by int("pin_iter", 0)
    var pinFailures by int("pin_fail", 0)
    var lockUntilElapsed by long("lock_until", 0L)
    var lockBoot by int("lock_boot", -1)

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) = sp.edit().putBoolean(key, value).apply()
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) = sp.edit().putInt(key, value).apply()
    }

    private fun long(key: String, def: Long) = object : ReadWriteProperty<Any?, Long> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getLong(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Long) = sp.edit().putLong(key, value).apply()
    }

    private fun string(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) = sp.edit().putString(key, value).apply()
    }
}

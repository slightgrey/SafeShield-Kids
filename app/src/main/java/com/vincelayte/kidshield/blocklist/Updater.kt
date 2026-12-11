package com.vincelayte.kidshield.blocklist

import android.content.Context
import com.vincelayte.kidshield.data.Prefs
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import javax.net.ssl.HttpsURLConnection

/**
 * Weekly blocklist download (FR-8). HTTPS only; a new list must parse and be at least half
 * the size of the current one (and ≥ [MIN_DOMAINS]) — otherwise the current list is kept, so a
 * broken or empty download can never switch protection off.
 *
 * While ad blocking is on, the ad list is refreshed too, from `adblock.txt` in the same folder
 * as the blocklist URL (by default the latest GitHub release).
 */
object Updater {
    private const val MIN_DOMAINS = 10_000
    private const val MAX_BYTES = 40 * 1024 * 1024

    /** Runs the update synchronously (call from a background thread). Returns a status line. */
    fun run(context: Context): String {
        val main = try {
            updateMain(context)
        } catch (e: Exception) {
            "Failed: ${e.javaClass.simpleName}: ${e.message}"
        }
        val result = if (Prefs.adBlock) {
            val ads = try {
                updateAds(context)
            } catch (e: Exception) {
                "failed: ${e.javaClass.simpleName}"
            }
            "$main · Ad list: $ads"
        } else main
        val stamped = "${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())} — $result"
        Prefs.lastUpdateResult = stamped
        return result
    }

    private fun updateMain(context: Context): String {
        BlocklistStore.load(context)
        val (set, canonical) = download(Prefs.updateUrl.trim()) ?: return lastError
        val current = BlocklistStore.mainSize
        if (set.size < MIN_DOMAINS || set.size < current / 2) {
            return "Rejected: only ${set.size} domains (current list has $current)"
        }
        BlocklistStore.replaceMain(context, canonical, set)
        return "Updated: ${set.size} domains"
    }

    private fun updateAds(context: Context): String {
        val (set, canonical) = download(adUrl(Prefs.updateUrl.trim())) ?: return lastError.lowercase()
        val current = BlocklistStore.storedAdCount()
        if (set.size < MIN_DOMAINS || set.size < current / 2) {
            return "rejected (${set.size} domains)"
        }
        BlocklistStore.replaceAds(context, canonical, set)
        return "updated, ${set.size} domains"
    }

    /** `…/blocklist.txt` → `…/adblock.txt` (same release / folder). */
    fun adUrl(blocklistUrl: String): String =
        blocklistUrl.substringBeforeLast('/') + "/" + BlocklistStore.AD_FILE

    @Volatile private var lastError = ""

    /** Downloads and parses one list; null (with [lastError] set) on any HTTP/size problem. */
    private fun download(address: String): Pair<DomainSet, ByteArray>? {
        val url = URL(address)
        if (url.protocol != "https") {
            lastError = "Skipped: update URL must start with https://"
            return null
        }
        val conn = url.openConnection() as HttpsURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "SafeShield-Kids")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                lastError = "Failed: HTTP $code"
                return null
            }
            val body = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    body.write(buf, 0, n)
                    if (body.size() > MAX_BYTES) {
                        lastError = "Failed: file larger than ${MAX_BYTES / 1_048_576} MB"
                        return null
                    }
                }
            }
            return DomainSet.fromWithBytes(body.toByteArray())
        } finally {
            conn.disconnect()
        }
    }
}

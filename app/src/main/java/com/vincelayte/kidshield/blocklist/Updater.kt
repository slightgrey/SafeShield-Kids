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
 * Weekly blocklist download (FR-8). HTTPS only; the new list must parse and be at least half
 * the size of the current one (and ≥ [MIN_DOMAINS]) — otherwise the current list is kept, so a
 * broken or empty download can never switch protection off.
 */
object Updater {
    private const val MIN_DOMAINS = 10_000
    private const val MAX_BYTES = 40 * 1024 * 1024

    /** Runs the update synchronously (call from a background thread). Returns a status line. */
    fun run(context: Context): String {
        val result = try {
            update(context)
        } catch (e: Exception) {
            "Failed: ${e.javaClass.simpleName}: ${e.message}"
        }
        val stamped = "${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())} — $result"
        Prefs.lastUpdateResult = stamped
        return result
    }

    private fun update(context: Context): String {
        BlocklistStore.load(context)
        val url = URL(Prefs.updateUrl.trim())
        if (url.protocol != "https") return "Skipped: update URL must start with https://"
        val conn = url.openConnection() as HttpsURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "KidShield")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return "Failed: HTTP $code"
            val body = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    body.write(buf, 0, n)
                    if (body.size() > MAX_BYTES) return "Failed: file larger than ${MAX_BYTES / 1_048_576} MB"
                }
            }
            val (finalSet, canonical) = DomainSet.fromWithBytes(body.toByteArray())
            val current = BlocklistStore.mainSize
            if (finalSet.size < MIN_DOMAINS || finalSet.size < current / 2) {
                return "Rejected: only ${finalSet.size} domains (current list has $current)"
            }
            BlocklistStore.replaceMain(context, canonical, finalSet)
            return "Updated: ${finalSet.size} domains"
        } finally {
            conn.disconnect()
        }
    }
}

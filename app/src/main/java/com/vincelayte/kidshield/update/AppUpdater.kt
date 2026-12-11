package com.vincelayte.kidshield.update

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.R
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.vpn.Notifications
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date
import javax.net.ssl.HttpsURLConnection

/**
 * In-app updates from GitHub releases.
 *
 * Check: GitHub's "latest release" API. Install: download the release APK to the cache, require its
 * SHA-256 to match the digest GitHub publishes for the asset, check the package name and version, then
 * hand it to Android's package installer, which asks the parent to confirm. Android itself refuses an
 * APK that isn't signed with the same key as the installed app.
 */
object AppUpdater {
    private const val TAG = "KidShield"
    private const val API = "https://api.github.com/repos/slightgrey/SafeShield-Kids/releases/latest"
    const val RELEASES_PAGE = "https://github.com/slightgrey/SafeShield-Kids/releases"
    private const val MAX_APK_BYTES = 50L * 1024 * 1024
    private const val ID_UPDATE = 3
    private const val DAY_MS = 24 * 60 * 60_000L

    data class Release(
        val tag: String,
        val version: String,
        val apkName: String,
        val apkUrl: String,
        val sha256: String,
        val size: Long,
        val notes: String,
    )

    sealed interface Check {
        data class Available(val release: Release) : Check
        data class UpToDate(val release: Release) : Check
        data class Failed(val message: String) : Check
    }

    /** Last release seen by a check in this process (the About screen shows its notes). */
    @Volatile var lastRelease: Release? = null
        private set

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** Asks GitHub for the latest release (background thread). Records the result in Prefs. */
    fun check(): Check {
        val result = try {
            val release = fetchLatest()
            lastRelease = release
            Prefs.appUpdateLatest = release.version
            if (isNewer(release.version, currentVersion)) Check.Available(release) else Check.UpToDate(release)
        } catch (e: Exception) {
            Log.w(TAG, "update check failed", e)
            Check.Failed(e.message ?: e.javaClass.simpleName)
        }
        Prefs.appUpdateCheckedAt = System.currentTimeMillis()
        Prefs.appUpdateResult = stamp(
            when (result) {
                is Check.Available -> "Version ${result.release.version} is available"
                is Check.UpToDate -> "Up to date"
                is Check.Failed -> "Check failed: ${result.message}"
            },
        )
        return result
    }

    /** Background check (weekly job, dashboard at most daily): notifies once per new version. */
    fun checkAndNotify(context: Context) {
        val result = check()
        if (result is Check.Available && Prefs.appUpdateNotified != result.release.version) {
            Prefs.appUpdateNotified = result.release.version
            notifyAvailable(context, result.release)
        }
    }

    /** True when the last check is older than a day. */
    fun checkDue(): Boolean = System.currentTimeMillis() - Prefs.appUpdateCheckedAt > DAY_MS

    /** True when a previous check found a newer version than the one running. */
    fun knownUpdate(): String? = Prefs.appUpdateLatest.takeIf { it.isNotEmpty() && isNewer(it, currentVersion) }

    private fun fetchLatest(): Release {
        val conn = URL(API).openConnection() as HttpsURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "SafeShield-Kids/$currentVersion")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) error("GitHub answered HTTP $code")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.getString("tag_name")
            val assets = json.getJSONArray("assets")
            val byName = (0 until assets.length()).map { assets.getJSONObject(it) }.associateBy { it.getString("name") }
            val name = pickApk(byName.keys) ?: error("release $tag has no APK")
            val a = byName.getValue(name)
            val digest = a.optString("digest", "")
            if (!digest.startsWith("sha256:")) error("the release has no checksum for $name")
            return Release(
                tag = tag,
                version = tag.removePrefix("v"),
                apkName = name,
                apkUrl = a.getString("browser_download_url"),
                sha256 = digest.removePrefix("sha256:").lowercase(),
                size = a.optLong("size", 0L),
                notes = cleanNotes(json.optString("body", "")),
            )
        } finally {
            conn.disconnect()
        }
    }

    /**
     * The release APK among the asset names: `SafeShield-Kids-*.apk`, or the pre-1.2.0 name `KidShield-*.apk`
     * (1.2.x releases ship both so that 1.1.0, which only knows the old name, can update).
     */
    internal fun pickApk(names: Collection<String>): String? =
        APK_PREFIXES.firstNotNullOfOrNull { prefix -> names.firstOrNull { it.startsWith(prefix) && it.endsWith(".apk") } }

    private val APK_PREFIXES = listOf("SafeShield-Kids-", "KidShield-")

    /** Release notes are Markdown written for GitHub; keep the text above the download table, unformatted. */
    internal fun cleanNotes(body: String): String = body
        .substringBefore("### Download")
        .lines()
        .map { it.trim().removePrefix("#").removePrefix("#").removePrefix("#").trim().replace("**", "").replace("`", "") }
        .filter { !it.startsWith("|") && !it.startsWith("<") }
        .joinToString("\n")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
        .take(1500)

    /** Numeric semver comparison: "1.10.0" > "1.9.2"; a pre-release suffix is ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** True when Android lets the app ask to install apps ("Install unknown apps"). */
    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    /**
     * Downloads and checks the APK (background thread). Returns the verified file, or throws with a
     * message for the parent. [progress] gets whole percents.
     */
    fun download(context: Context, release: Release, progress: (Int) -> Unit): File {
        if (!release.apkUrl.startsWith("https://")) error("download link is not HTTPS")
        if (release.size > MAX_APK_BYTES) error("APK is too large")
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "update.apk")
        val sha = MessageDigest.getInstance("SHA-256")
        val conn = URL(release.apkUrl).openConnection() as HttpsURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "SafeShield-Kids/$currentVersion")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) error("download failed (HTTP $code)")
            val total = release.size.takeIf { it > 0 } ?: conn.contentLengthLong
            var done = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_APK_BYTES) error("APK is too large")
                        sha.update(buf, 0, n)
                        out.write(buf, 0, n)
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { lastPct = pct; progress(pct) }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val actual = sha.digest().joinToString("") { "%02x".format(it) }
        if (actual != release.sha256) {
            file.delete()
            error("the download is damaged or was changed (checksum mismatch)")
        }
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: run { file.delete(); error("the download is not a valid APK") }
        if (info.packageName != context.packageName) {
            file.delete()
            error("the APK is for a different app (${info.packageName})")
        }
        val newCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        if (newCode <= BuildConfig.VERSION_CODE) {
            file.delete()
            error("the APK is not newer than this version")
        }
        return file
    }

    /** Hands the verified APK to Android's installer; [InstallResultReceiver] shows the confirmation. */
    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // Mutable: the installer adds the status and the confirmation intent as extras.
                val callback = PendingIntent.getBroadcast(
                    context, sessionId,
                    Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(sessionId)
            throw e
        }
        Prefs.appUpdateResult = stamp("Installing — confirm on the next screen")
    }

    private fun notifyAvailable(context: Context, release: Release) {
        Notifications.ensureChannels(context)
        val n = Notification.Builder(context, Notifications.CHANNEL_PARENT)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("SafeShield Kids ${release.version} is available")
            .setContentText("Parents: open SafeShield Kids → About & updates to install it.")
            .setAutoCancel(true)
            .setContentIntent(Notifications.openAppIntent(context, 3, openAbout = true))
            .build()
        try {
            context.getSystemService(NotificationManager::class.java).notify(ID_UPDATE, n)
        } catch (e: SecurityException) {
            Log.w(TAG, "update notification not allowed", e)
        }
    }

    internal fun stamp(message: String) =
        "${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())} — $message"
}

/** Receives the package installer's result for an update session. Not exported. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    try {
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        Prefs.appUpdateResult = AppUpdater.stamp("Couldn't open the installer: ${e.javaClass.simpleName}")
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Prefs.appUpdateResult = AppUpdater.stamp("Update installed")
            PackageInstaller.STATUS_FAILURE_ABORTED -> Prefs.appUpdateResult = AppUpdater.stamp("Update cancelled")
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status"
                Prefs.appUpdateResult = AppUpdater.stamp("Install failed: $msg")
            }
        }
    }
}

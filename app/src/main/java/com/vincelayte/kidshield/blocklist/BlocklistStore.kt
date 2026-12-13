package com.vincelayte.kidshield.blocklist

import android.content.Context
import android.util.Log
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.data.Prefs
import java.io.File

/**
 * Owns the active [FilterPolicy]. The blocklist lives in filesDir/blocklist.txt: copied from
 * the APK's bundled asset on first run / app update, or replaced by the weekly download.
 * The optional ad list works the same way in filesDir/adblock.txt and is only loaded into
 * memory while ad blocking is on.
 */
object BlocklistStore {
    private const val TAG = "KidShield"
    private const val FILE = "blocklist.txt"
    private const val ASSET = "blocklist.txt"
    const val AD_FILE = "adblock.txt"
    private const val GOOGLE_ASSET = "google_domains.txt"

    @Volatile var policy: FilterPolicy = FilterPolicy(DomainSet.EMPTY, emptySet(), emptySet(), SafeSearch(listOf("google.com")))
        private set
    @Volatile var loaded = false
        private set
    private val ready = java.util.concurrent.CountDownLatch(1)

    /**
     * Blocks until the first load finishes (or [timeoutMs] passes). The VPN can come up before the
     * list is in memory (e.g. right after a crash restart); DNS answers wait instead of slipping through.
     */
    fun awaitLoaded(timeoutMs: Long): Boolean =
        loaded || ready.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)

    private var main: DomainSet = DomainSet.EMPTY
    private var ads: DomainSet = DomainSet.EMPTY
    private var safeSearch: SafeSearch = policy.safeSearch

    fun listFile(context: Context) = File(context.filesDir, FILE)
    fun adFile(context: Context) = File(context.filesDir, AD_FILE)

    /** Loads everything off the main thread. Safe to call more than once. */
    fun loadAsync(context: Context) {
        val app = context.applicationContext
        Thread({ load(app) }, "blocklist-load").start()
    }

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val t0 = System.currentTimeMillis()
        safeSearch = SafeSearch(context.assets.open(GOOGLE_ASSET).bufferedReader().readLines().filter { it.isNotBlank() })
        val file = listFile(context)
        val needsBundled = !file.exists() ||
            (Prefs.listSource == "bundled" && Prefs.listBundledVersion != BuildConfig.VERSION_CODE)
        if (needsBundled) installBundled(context)
        main = try {
            DomainSet.from(file.readBytes())
        } catch (e: Exception) {
            Log.e(TAG, "Blocklist unreadable, reinstalling bundled copy", e)
            installBundled(context)
            DomainSet.from(file.readBytes())
        }
        if (main.size == 0 && Prefs.listSource != "bundled") {
            installBundled(context)
            main = DomainSet.from(file.readBytes())
        }
        Prefs.listCount = main.size
        if (Prefs.adBlock) ads = loadAds(context)
        rebuild()
        loaded = true
        ready.countDown()
        if (BuildConfig.DEBUG) Log.d(TAG, "Blocklist loaded: ${main.size} domains, ads ${ads.size}, in ${System.currentTimeMillis() - t0} ms")
    }

    private fun installBundled(context: Context) {
        val tmp = File(context.filesDir, "$FILE.tmp")
        context.assets.open(ASSET).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        tmp.renameTo(listFile(context))
        Prefs.listSource = "bundled"
        Prefs.listBundledVersion = BuildConfig.VERSION_CODE
        Prefs.listUpdatedAt = File(context.applicationInfo.sourceDir).lastModified()
    }

    /** Reads the ad list from filesDir, (re)installing the bundled copy when needed. */
    private fun loadAds(context: Context): DomainSet {
        val file = adFile(context)
        val needsBundled = !file.exists() ||
            (Prefs.adSource == "bundled" && Prefs.adBundledVersion != BuildConfig.VERSION_CODE)
        if (needsBundled) installBundledAds(context)
        var set = try { DomainSet.from(file.readBytes()) } catch (e: Exception) { DomainSet.EMPTY }
        if (set.size == 0) {
            installBundledAds(context)
            set = DomainSet.from(file.readBytes())
        }
        Prefs.adCount = set.size
        return set
    }

    private fun installBundledAds(context: Context) {
        val tmp = File(context.filesDir, "$AD_FILE.tmp")
        context.assets.open(AD_FILE).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        if (!tmp.renameTo(adFile(context))) {
            adFile(context).delete()
            tmp.renameTo(adFile(context))
        }
        Prefs.adSource = "bundled"
        Prefs.adBundledVersion = BuildConfig.VERSION_CODE
        Prefs.adUpdatedAt = File(context.applicationInfo.sourceDir).lastModified()
    }

    /** Turns ad blocking on or off (call off the main thread: turning on reads ~2 MB). */
    @Synchronized
    fun setAdBlock(context: Context, on: Boolean) {
        Prefs.adBlock = on
        ads = if (on) loadAds(context) else DomainSet.EMPTY
        rebuild()
    }

    /** Replaces the main list with an already-validated canonical file (used by the updater). */
    @Synchronized
    fun replaceMain(context: Context, canonical: ByteArray, set: DomainSet) {
        replaceFile(context, FILE, canonical)
        main = set
        Prefs.listSource = "downloaded"
        Prefs.listCount = set.size
        Prefs.listUpdatedAt = System.currentTimeMillis()
        rebuild()
    }

    /** Replaces the ad list with an already-validated canonical file (used by the updater). */
    @Synchronized
    fun replaceAds(context: Context, canonical: ByteArray, set: DomainSet) {
        replaceFile(context, AD_FILE, canonical)
        if (Prefs.adBlock) ads = set
        Prefs.adSource = "downloaded"
        Prefs.adCount = set.size
        Prefs.adUpdatedAt = System.currentTimeMillis()
        rebuild()
    }

    private fun replaceFile(context: Context, name: String, bytes: ByteArray) {
        val tmp = File(context.filesDir, "$name.tmp")
        val dest = File(context.filesDir, name)
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(dest)) {
            dest.delete()
            tmp.renameTo(dest)
        }
    }

    val mainSize: Int get() = main.size
    val adsSize: Int get() = ads.size

    /** Size of the stored ad list (loaded or not), for validating downloads. */
    fun storedAdCount(): Int = if (ads.size > 0) ads.size else Prefs.adCount

    /** Re-reads the parent's custom lists (FR-4) and the YouTube switch. Takes effect on the next query. */
    @Synchronized
    fun rebuild() {
        policy = FilterPolicy(main, parseList(Prefs.customBlock), parseList(Prefs.allowList), safeSearch, ads, Prefs.youtubeRestricted)
    }

    fun parseList(text: String): Set<String> =
        text.lineSequence().mapNotNull { DomainSet.normalizeLine(it) }.toHashSet()
}

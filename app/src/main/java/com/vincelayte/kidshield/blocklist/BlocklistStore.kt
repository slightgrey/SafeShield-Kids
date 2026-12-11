package com.vincelayte.kidshield.blocklist

import android.content.Context
import android.util.Log
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.data.Prefs
import java.io.File

/**
 * Owns the active [FilterPolicy]. The blocklist lives in filesDir/blocklist.txt: copied from
 * the APK's bundled asset on first run / app update, or replaced by the weekly download.
 */
object BlocklistStore {
    private const val TAG = "KidShield"
    private const val FILE = "blocklist.txt"
    private const val ASSET = "blocklist.txt"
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
    private var safeSearch: SafeSearch = policy.safeSearch

    fun listFile(context: Context) = File(context.filesDir, FILE)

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
        rebuild()
        loaded = true
        ready.countDown()
        if (BuildConfig.DEBUG) Log.d(TAG, "Blocklist loaded: ${main.size} domains in ${System.currentTimeMillis() - t0} ms")
    }

    private fun installBundled(context: Context) {
        val tmp = File(context.filesDir, "$FILE.tmp")
        context.assets.open(ASSET).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        tmp.renameTo(listFile(context))
        Prefs.listSource = "bundled"
        Prefs.listBundledVersion = BuildConfig.VERSION_CODE
        Prefs.listUpdatedAt = File(context.applicationInfo.sourceDir).lastModified()
    }

    /** Replaces the main list with an already-validated canonical file (used by the updater). */
    @Synchronized
    fun replaceMain(context: Context, canonical: ByteArray, set: DomainSet) {
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.writeBytes(canonical)
        if (!tmp.renameTo(listFile(context))) {
            listFile(context).delete()
            tmp.renameTo(listFile(context))
        }
        main = set
        Prefs.listSource = "downloaded"
        Prefs.listCount = set.size
        Prefs.listUpdatedAt = System.currentTimeMillis()
        rebuild()
    }

    val mainSize: Int get() = main.size

    /** Re-reads the parent's custom lists (FR-4). Takes effect on the next query. */
    @Synchronized
    fun rebuild() {
        policy = FilterPolicy(main, parseList(Prefs.customBlock), parseList(Prefs.allowList), safeSearch)
    }

    fun parseList(text: String): Set<String> =
        text.lineSequence().mapNotNull { DomainSet.normalizeLine(it) }.toHashSet()
}

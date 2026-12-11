package com.vincelayte.kidshield.data

import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/** Blocked-today counters (FR-19). Only numbers are kept — never which domains (§8). */
object Stats {
    private val count = AtomicInteger(-1)
    private val ads = AtomicInteger(0)
    @Volatile private var day = ""
    @Volatile private var lastSaved = 0L

    @Synchronized
    private fun ensureDay() {
        val today = LocalDate.now().toString()
        if (count.get() < 0) {
            day = Prefs.blockedDay
            val same = day == today
            count.set(if (same) Prefs.blockedCount else 0)
            ads.set(if (same) Prefs.adsBlockedCount else 0)
        }
        if (day != today) {
            day = today
            count.set(0)
            ads.set(0)
            save(force = true)
        }
    }

    /** An adult / custom-blocked lookup. */
    fun recordBlocked() {
        ensureDay()
        count.incrementAndGet()
        save(force = false)
    }

    /** A lookup blocked by the optional ad list. */
    fun recordAdBlocked() {
        ensureDay()
        ads.incrementAndGet()
        save(force = false)
    }

    fun blockedToday(): Int {
        ensureDay()
        return count.get()
    }

    fun adsBlockedToday(): Int {
        ensureDay()
        return ads.get()
    }

    fun save(force: Boolean = true) {
        val now = Device.elapsed()
        if (!force && now - lastSaved < 10_000) return
        lastSaved = now
        Prefs.blockedDay = day
        Prefs.blockedCount = count.get().coerceAtLeast(0)
        Prefs.adsBlockedCount = ads.get().coerceAtLeast(0)
    }
}

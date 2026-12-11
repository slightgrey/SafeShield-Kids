package com.vincelayte.kidshield.data

import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/** Blocked-today counter (FR-19). Only a number is kept — never which domains (§8). */
object Stats {
    private val count = AtomicInteger(-1)
    @Volatile private var day = ""
    @Volatile private var lastSaved = 0L

    @Synchronized
    private fun ensureDay() {
        val today = LocalDate.now().toString()
        if (count.get() < 0) {
            day = Prefs.blockedDay
            count.set(if (day == today) Prefs.blockedCount else 0)
        }
        if (day != today) {
            day = today
            count.set(0)
            save(force = true)
        }
    }

    fun recordBlocked() {
        ensureDay()
        count.incrementAndGet()
        save(force = false)
    }

    fun blockedToday(): Int {
        ensureDay()
        return count.get()
    }

    fun save(force: Boolean = true) {
        val now = Device.elapsed()
        if (!force && now - lastSaved < 10_000) return
        lastSaved = now
        Prefs.blockedDay = day
        Prefs.blockedCount = count.get().coerceAtLeast(0)
    }
}

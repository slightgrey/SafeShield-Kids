package com.vincelayte.kidshield.data

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings

/**
 * Clock-safe timing. Lockouts and pauses use elapsedRealtime (can't be changed by the user)
 * together with the boot count, so changing the system clock doesn't shorten them.
 */
object Device {
    @Volatile private var cachedBootCount = -1

    /** Constant for the lifetime of the process, so it's read once. */
    fun bootCount(context: Context): Int {
        if (cachedBootCount < 0) {
            cachedBootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }
        return cachedBootCount
    }

    fun elapsed() = SystemClock.elapsedRealtime()

    val isXiaomi: Boolean
        get() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }
}

/** Parent-initiated timed pause (FR-20). The VPN stays up; only filtering is skipped. */
object Pause {
    @Volatile private var untilElapsed = -1L

    fun load(context: Context) {
        untilElapsed = if (Prefs.pauseBoot == Device.bootCount(context)) Prefs.pauseUntilElapsed else 0L
    }

    fun start(context: Context, minutes: Int) {
        val until = Device.elapsed() + minutes * 60_000L
        Prefs.pauseBoot = Device.bootCount(context)
        Prefs.pauseUntilElapsed = until
        untilElapsed = until
    }

    fun stop() {
        Prefs.pauseUntilElapsed = 0L
        untilElapsed = 0L
    }

    /** Hot path: called for every DNS query. A reboot ends the pause. */
    fun isPaused(): Boolean = untilElapsed > 0 && Device.elapsed() < untilElapsed

    fun remainingMs(): Long = if (isPaused()) untilElapsed - Device.elapsed() else 0

    fun remainingMinutes(): Long = (remainingMs() + 59_999) / 60_000
}

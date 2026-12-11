package com.vincelayte.kidshield.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun versionComparison() {
        assertTrue(AppUpdater.isNewer("1.1.0", "1.0.1"))
        assertTrue(AppUpdater.isNewer("v1.0.2", "1.0.1"))
        assertTrue(AppUpdater.isNewer("1.10.0", "1.9.9"))
        assertTrue(AppUpdater.isNewer("2.0", "1.9.9"))
        assertFalse(AppUpdater.isNewer("1.0.1", "1.0.1"))
        assertFalse(AppUpdater.isNewer("1.0.0", "1.0.1"))
        assertFalse(AppUpdater.isNewer("1.0.1-beta", "1.0.1"))
        assertFalse(AppUpdater.isNewer("", "1.0.1"))
    }

    @Test
    fun apkAssetIsPicked() {
        val names = listOf("blocklist.txt", "KidShield-v1.2.0.apk", "SafeShield-Kids-v1.2.0.apk", "adblock.txt")
        assertEquals("SafeShield-Kids-v1.2.0.apk", AppUpdater.pickApk(names))
        assertEquals("KidShield-v1.1.0.apk", AppUpdater.pickApk(listOf("blocklist.txt", "KidShield-v1.1.0.apk")))
        assertEquals(null, AppUpdater.pickApk(listOf("blocklist.txt", "SafeShield-Kids-v1.2.0.apk.sha256")))
    }

    @Test
    fun releaseNotesAreCleaned() {
        val body = "**Bug fix for HyperOS.** Installs over 1.0.0.\n\n### What's new\n- Fixed the [battery](https://x.y) step\n" +
            "\n### Download\n| | File | For |\n|---|---|---|\n| 📱 | **[KidShield.apk](https://x)** | phones |"
        assertEquals("Bug fix for HyperOS. Installs over 1.0.0.\n\nWhat's new\n- Fixed the battery step",
            AppUpdater.cleanNotes(body))
    }
}

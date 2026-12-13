package com.vincelayte.kidshield.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class UpstreamProviderTest {
    @Test fun familyFallsBackToFamilyOnly() {
        assertEquals(listOf("1.1.1.3", "1.0.0.3", "185.228.168.168", "94.140.14.15"), UpstreamProvider.order("cloudflare", true))
        assertEquals(listOf("94.140.14.15", "94.140.15.16", "1.1.1.3", "185.228.168.168"), UpstreamProvider.order("adguard", true))
    }

    @Test fun openYouTubeSkipsBackupsThatRestrictIt() {
        assertEquals(listOf("1.1.1.3", "1.0.0.3"), UpstreamProvider.order("cloudflare", false))
        assertEquals(listOf("185.228.168.168", "185.228.169.168", "1.1.1.3"), UpstreamProvider.order("cleanbrowsing", false))
    }

    @Test fun normalFallsBackToNormalOnly() {
        for (restricted in listOf(true, false)) {
            assertEquals(listOf("8.8.8.8", "8.8.4.4", "1.1.1.1"), UpstreamProvider.order("google", restricted))
            assertEquals(listOf("1.1.1.1", "1.0.0.1", "8.8.8.8"), UpstreamProvider.order("cloudflare_normal", restricted))
        }
    }

    @Test fun networkHasNoServersAndUnknownIsFamily() {
        assertEquals(emptyList<String>(), UpstreamProvider.order("network", true))
        assertEquals(UpstreamProvider.CLOUDFLARE, UpstreamProvider.byKey("gone"))
    }
}

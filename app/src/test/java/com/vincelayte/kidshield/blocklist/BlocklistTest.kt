package com.vincelayte.kidshield.blocklist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BlocklistTest {
    private fun set(vararg lines: String) = DomainSet.from(lines.joinToString("") { "$it\n" }.toByteArray())

    @Test fun exactAndParentMatch() {
        val s = set("bad.com", "evil.org", "sub.mixed.net")
        assertEquals(3, s.size)
        assertTrue(s.matches("bad.com"))
        assertTrue(s.matches("www.bad.com"))
        assertTrue(s.matches("a.b.c.bad.com"))
        assertTrue(s.matches("x.sub.mixed.net"))
        assertFalse(s.matches("mixed.net"))
        assertFalse(s.matches("notbad.com"))
        assertFalse(s.matches("bad.com.au"))
        assertFalse(s.matches("com"))
    }

    @Test fun unsortedAndHostsInputIsNormalised() {
        val raw = """
            # comment
            0.0.0.0 Zeta.com
            127.0.0.1 alpha.com # trailing
            *.wild.net
            ||adblock.org^
            alpha.com
            not a domain line
            localhost
            https://site.io/path
        """.trimIndent().toByteArray()
        val s = DomainSet.from(raw)
        assertEquals(5, s.size)
        listOf("zeta.com", "alpha.com", "wild.net", "adblock.org", "site.io").forEach { assertTrue(it, s.matches(it)) }
        assertFalse(s.matches("localhost"))
    }

    @Test fun emptyAndInvalid() {
        assertEquals(0, DomainSet.from(ByteArray(0)).size)
        assertFalse(DomainSet.EMPTY.matches("a.com"))
        assertNull(DomainSet.normalizeLine("bücher.de"))
        assertNull(DomainSet.normalizeLine("nodot"))
        assertNull(DomainSet.normalizeLine("bad..com"))
        assertEquals("xn--bcher-kva.de", DomainSet.normalizeLine("XN--BCHER-KVA.DE."))
    }

    @Test fun bundledListIsCanonicalAndMatches() {
        val f = listOf(File("src/main/assets/blocklist.txt"), File("app/src/main/assets/blocklist.txt")).first { it.exists() }
        val bytes = f.readBytes()
        val rt = Runtime.getRuntime()
        System.gc()
        val before = rt.totalMemory() - rt.freeMemory()
        val s = DomainSet.from(bytes)
        val lines = bytes.count { it == '\n'.code.toByte() }
        assertEquals("bundled list must be canonical (no re-sort at runtime)", lines, s.size)
        assertTrue(s.size > 100_000)
        assertTrue(s.matches("blocked.kidshield.test"))
        assertTrue(s.matches("www.blocked.kidshield.test"))
        assertFalse(s.matches("example.com"))
        assertFalse(s.matches("google.com"))
        assertFalse(s.matches("android.vincelayte.me"))
        System.gc()
        val usedMb = (rt.totalMemory() - rt.freeMemory() - before) / 1_048_576.0
        println("DomainSet: ${s.size} domains, file ${bytes.size / 1024} KB, ~%.1f MB extra heap".format(usedMb))
        // timing
        val t0 = System.nanoTime()
        repeat(100_000) { s.matches("cdn$it.static.example.com") }
        println("100k lookups: ${(System.nanoTime() - t0) / 1_000_000} ms")
    }

    private val policy = FilterPolicy(
        main = set("bad.com"),
        customBlock = setOf("custom.org"),
        allow = setOf("ok.bad.com"),
        safeSearch = SafeSearch(listOf("google.com", "google.co.uk")),
    )

    @Test fun policyOrder() {
        assertEquals(Verdict.Block, policy.decide("bad.com"))
        assertEquals(Verdict.Block, policy.decide("x.custom.org"))
        assertEquals(Verdict.Forward, policy.decide("ok.bad.com"))       // allow wins
        assertEquals(Verdict.Forward, policy.decide("a.ok.bad.com"))
        assertEquals(Verdict.Block, policy.decide("dns.google"))         // DoH
        assertEquals(Verdict.Block, policy.decide("mozilla.cloudflare-dns.com"))
        assertEquals(Verdict.Block, policy.decide("anything.xxx"))       // adult TLD
        assertEquals(Verdict.NxDomain, policy.decide("use-application-dns.net"))
        assertEquals(Verdict.Forward, policy.decide("example.com"))
        assertEquals(Verdict.Forward, policy.decide("localhost"))
        assertEquals(Verdict.Forward, policy.decide("bad.com", paused = true))
        assertEquals(Verdict.NxDomain, policy.decide("use-application-dns.net", paused = true))
    }

    @Test fun safeSearch() {
        assertEquals(Verdict.Rewrite(SafeSearch.GOOGLE_SAFE), policy.decide("www.google.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.GOOGLE_SAFE), policy.decide("google.co.uk"))
        assertEquals(Verdict.Forward, policy.decide("mail.google.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.BING_SAFE), policy.decide("www.bing.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.DDG_SAFE), policy.decide("duckduckgo.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.YOUTUBE_SAFE), policy.decide("m.youtube.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.YOUTUBE_SAFE), policy.decide("youtubei.googleapis.com"))
        assertEquals(Verdict.Forward, policy.decide("www.youtube.com", paused = true))
    }

    @Test fun youtubeSwitchOffKeepsSearchSafe() {
        val open = FilterPolicy(
            main = set("bad.com"),
            customBlock = emptySet(),
            allow = emptySet(),
            safeSearch = SafeSearch(listOf("google.com")),
            restrictYouTube = false,
        )
        listOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtubei.googleapis.com", "youtube.googleapis.com", "www.youtube-nocookie.com")
            .forEach { assertEquals(it, Verdict.Forward, open.decide(it)) }
        assertEquals(Verdict.Rewrite(SafeSearch.GOOGLE_SAFE), open.decide("www.google.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.BING_SAFE), open.decide("www.bing.com"))
        assertEquals(Verdict.Rewrite(SafeSearch.DDG_SAFE), open.decide("duckduckgo.com"))
        assertEquals(Verdict.Block, open.decide("bad.com"))
    }

    @Test fun adBlocking() {
        val withAds = FilterPolicy(
            main = set("bad.com"),
            customBlock = emptySet(),
            allow = setOf("ok.ads.net"),
            safeSearch = SafeSearch(listOf("google.com")),
            ads = set("ads.net", "doubleclick.net"),
        )
        assertEquals(Verdict.BlockAd, withAds.decide("googleads.g.doubleclick.net"))
        assertEquals(Verdict.BlockAd, withAds.decide("ads.net"))
        assertEquals(Verdict.Forward, withAds.decide("ok.ads.net"))           // allow wins
        assertEquals(Verdict.Block, withAds.decide("bad.com"))                // adult list first
        assertEquals(Verdict.Forward, withAds.decide("ads.net", paused = true))
        assertEquals(Verdict.Rewrite(SafeSearch.GOOGLE_SAFE), withAds.decide("www.google.com"))
        assertEquals(Verdict.Forward, policy.decide("doubleclick.net"))       // no ad list = off
    }
}

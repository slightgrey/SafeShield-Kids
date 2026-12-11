package com.vincelayte.kidshield.dns

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun parsesQueryAndLowercases() {
        val q = Dns.buildQuery(0x1234, "WWW.Example.COM", Dns.TYPE_A)
        val parsed = Dns.parseQuery(q)!!
        assertEquals(0x1234, parsed.id)
        assertEquals("www.example.com", parsed.name)
        assertEquals(Dns.TYPE_A, parsed.type)
        assertEquals(1, parsed.additionalCount)
    }

    @Test fun rejectsResponsesAndMultiQuestion() {
        val q = Dns.buildQuery(1, "a.com", Dns.TYPE_A)
        q[2] = (q[2].toInt() or 0x80).toByte()
        assertNull(Dns.parseQuery(q))
        val q2 = Dns.buildQuery(1, "a.com", Dns.TYPE_A)
        q2[5] = 2
        assertNull(Dns.parseQuery(q2))
    }

    @Test fun rejectsPointerLoop() {
        // header + pointer to itself at offset 12
        val msg = bytes(0, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0, 12, 0, 1, 0, 1)
        assertNull(Dns.parseQuery(msg))
    }

    @Test fun blockedAnswerIsZeroAddress() {
        val q = Dns.buildQuery(7, "bad.example", Dns.TYPE_A)
        val parsed = Dns.parseQuery(q)!!
        val r = Dns.blockedResponse(q, 0, parsed)
        val ans = Dns.parseAnswers(r, r.size, 7, Dns.TYPE_A)!!
        assertEquals(1, ans.records.size)
        assertArrayEquals(ByteArray(4), ans.records[0])
        assertEquals(Dns.BLOCKED_TTL, ans.minTtl)
        // RD copied, RA set, QR set
        assertEquals(0x8180, ((r[2].toInt() and 0xFF) shl 8) or (r[3].toInt() and 0xFF))
    }

    @Test fun blockedAaaaAndOtherTypes() {
        val q6 = Dns.buildQuery(8, "bad.example", Dns.TYPE_AAAA)
        val r6 = Dns.blockedResponse(q6, 0, Dns.parseQuery(q6)!!)
        assertArrayEquals(ByteArray(16), Dns.parseAnswers(r6, r6.size, 8, Dns.TYPE_AAAA)!!.records[0])
        val qh = Dns.buildQuery(9, "bad.example", 65)
        val rh = Dns.blockedResponse(qh, 0, Dns.parseQuery(qh)!!)
        assertEquals(0, Dns.parseAnswers(rh, rh.size, 9, 65)!!.records.size)
    }

    @Test fun nxdomainHasRcode3() {
        val q = Dns.buildQuery(3, "use-application-dns.net", Dns.TYPE_A)
        val r = Dns.errorResponse(q, 0, Dns.parseQuery(q)!!, Dns.RCODE_NXDOMAIN)
        assertEquals(3, r[3].toInt() and 0xF)
        assertNull(Dns.parseAnswers(r, r.size, 3, Dns.TYPE_A))
    }

    @Test fun ednsAddedOnlyWhenMissing() {
        val plain = Dns.buildQuery(5, "a.com", Dns.TYPE_A).copyOfRange(0, 12 + 7 + 4)
        plain[11] = 0 // arcount 0
        val parsed = Dns.parseQuery(plain)!!
        assertEquals(0, parsed.additionalCount)
        val e = Dns.withEdns(plain, 0, plain.size, parsed)
        assertEquals(plain.size + 11, e.size)
        assertEquals(1, Dns.parseQuery(e)!!.additionalCount)
        val already = Dns.buildQuery(5, "a.com", Dns.TYPE_A)
        assertEquals(already.size, Dns.withEdns(already, 0, already.size, Dns.parseQuery(already)!!).size)
    }

    @Test fun addressResponseRoundTrip() {
        val q = Dns.buildQuery(11, "www.google.com", Dns.TYPE_A)
        val ip = bytes(216, 239, 38, 120)
        val r = Dns.addressResponse(q, 0, Dns.parseQuery(q)!!, Dns.TYPE_A, listOf(ip), 300)
        val ans = Dns.parseAnswers(r, r.size, 11, Dns.TYPE_A)!!
        assertArrayEquals(ip, ans.records[0])
        assertEquals(300, ans.minTtl)
    }

    @Test fun parsesCompressedUpstreamAnswer() {
        // Response for a.com A with CNAME b.a.com + A record, names compressed.
        val q = Dns.buildQuery(0x0102, "a.com", Dns.TYPE_A).copyOfRange(0, 12 + 7 + 4)
        val answer = bytes(
            0xC0, 12, 0, 5, 0, 1, 0, 0, 0, 30, 0, 4, 1, 'b'.code, 0xC0, 12, // CNAME → b.a.com
            0xC0, 23, 0, 1, 0, 1, 0, 0, 0, 20, 0, 4, 10, 0, 0, 1,          // A 10.0.0.1
        )
        val msg = q + answer
        msg[2] = 0x81.toByte(); msg[3] = 0x80.toByte(); msg[7] = 2; msg[11] = 0
        val ans = Dns.parseAnswers(msg, msg.size, 0x0102, Dns.TYPE_A)
        assertNotNull(ans)
        assertEquals(1, ans!!.records.size)
        assertArrayEquals(bytes(10, 0, 0, 1), ans.records[0])
        assertEquals(20, ans.minTtl)
    }

    @Test fun answersIgnoreWrongId() {
        val q = Dns.buildQuery(1, "a.com", Dns.TYPE_A)
        val r = Dns.blockedResponse(q, 0, Dns.parseQuery(q)!!)
        assertNull(Dns.parseAnswers(r, r.size, 2, Dns.TYPE_A))
    }
}

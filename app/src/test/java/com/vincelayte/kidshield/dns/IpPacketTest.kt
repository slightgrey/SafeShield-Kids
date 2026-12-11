package com.vincelayte.kidshield.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IpPacketTest {

    private fun ipv4Udp(payload: ByteArray, srcPort: Int = 40000, dstPort: Int = 53): ByteArray {
        val total = 20 + 8 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45; Bytes.put16(p, 2, total); p[8] = 64; p[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 2).copyInto(p, 12)
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 16)
        Bytes.put16(p, 20, srcPort); Bytes.put16(p, 22, dstPort); Bytes.put16(p, 24, 8 + payload.size)
        payload.copyInto(p, 28)
        return p
    }

    private fun ipv6Udp(payload: ByteArray): ByteArray {
        val p = ByteArray(40 + 8 + payload.size)
        p[0] = 0x60; Bytes.put16(p, 4, 8 + payload.size); p[6] = 17; p[7] = 64
        p[8] = 0xfd.toByte(); p[23] = 2   // fd00::2
        p[24] = 0xfd.toByte(); p[39] = 1  // fd00::1
        Bytes.put16(p, 40, 50000); Bytes.put16(p, 42, 53); Bytes.put16(p, 44, 8 + payload.size)
        payload.copyInto(p, 48)
        return p
    }

    /** Ones'-complement sum over [len] bytes; a valid checksummed block sums to 0xFFFF. */
    private fun onesSum(b: ByteArray, off: Int, len: Int, init: Long = 0): Int {
        var s = init
        var i = off
        while (i + 1 < off + len) { s += Bytes.u16(b, i); i += 2 }
        if (i < off + len) s += (b[i].toInt() and 0xFF) shl 8
        while (s ushr 16 != 0L) s = (s and 0xFFFF) + (s ushr 16)
        return s.toInt()
    }

    private fun pseudo4(p: ByteArray, proto: Int, len: Int): Long =
        onesSum(p, 12, 8).toLong() + proto + len

    private fun pseudo6(p: ByteArray, proto: Int, len: Int): Long =
        onesSum(p, 8, 32).toLong() + len + proto

    @Test fun parsesIpv4Udp() {
        val pkt = IpPacket.parse(ipv4Udp(byteArrayOf(1, 2, 3)))!!
        assertEquals(4, pkt.version)
        assertTrue(pkt.isUdp)
        assertEquals(53, pkt.destinationPort())
        assertEquals(3, pkt.udpPayloadLength)
    }

    @Test fun rejectsFragmentsAndGarbage() {
        val raw = ipv4Udp(byteArrayOf(1))
        raw[6] = 0x20 // MF flag
        assertNull(IpPacket.parse(raw))
        assertNull(IpPacket.parse(ByteArray(10)))
        assertNull(IpPacket.parse(ByteArray(40).also { it[0] = 0x50 }))
    }

    @Test fun udpReplyV4SwapsAndChecksums() {
        val req = IpPacket.parse(ipv4Udp(byteArrayOf(9, 9, 9, 9, 9)))!!
        val payload = byteArrayOf(1, 2, 3, 4, 5, 6, 7)
        val out = PacketBuilder.udpReply(req, payload)
        val r = IpPacket.parse(out)!!
        assertEquals(53, r.sourcePort())
        assertEquals(40000, r.destinationPort())
        assertEquals(1, out[15].toInt()) // src = 10.111.222.1
        assertEquals(2, out[19].toInt()) // dst = 10.111.222.2
        assertEquals(0xFFFF, onesSum(out, 0, 20))
        assertEquals(0xFFFF, onesSum(out, 20, 8 + payload.size, pseudo4(out, 17, 8 + payload.size)))
    }

    @Test fun udpReplyV6Checksums() {
        val req = IpPacket.parse(ipv6Udp(byteArrayOf(1, 2)))!!
        assertEquals(6, req.version)
        val out = PacketBuilder.udpReply(req, byteArrayOf(5, 6, 7))
        assertEquals(1, out[23].toInt())
        assertEquals(0xFFFF, onesSum(out, 40, 11, pseudo6(out, 17, 11)))
    }

    @Test fun tcpResetForSyn() {
        val p = ByteArray(40)
        p[0] = 0x45; Bytes.put16(p, 2, 40); p[8] = 64; p[9] = 6
        byteArrayOf(10, 0, 0, 2).copyInto(p, 12); byteArrayOf(8, 8, 8, 8).copyInto(p, 16)
        Bytes.put16(p, 20, 51000); Bytes.put16(p, 22, 443)
        Bytes.put32(p, 24, 1000L); p[32] = 0x50; p[33] = 0x02 // SYN
        val out = PacketBuilder.tcpReset(IpPacket.parse(p)!!)
        assertNotNull(out)
        out!!
        assertEquals(0x14, out[33].toInt()) // RST|ACK
        assertEquals(1001L, Bytes.u32(out, 28)) // ack = seq + 1 (SYN)
        assertEquals(443, Bytes.u16(out, 20))
        assertEquals(0xFFFF, onesSum(out, 20, 20, pseudo4(out, 6, 20)))
        // A RST is never answered
        p[33] = 0x04
        assertNull(PacketBuilder.tcpReset(IpPacket.parse(p)!!))
    }

    @Test fun tcpResetForAck() {
        val p = ByteArray(40)
        p[0] = 0x45; Bytes.put16(p, 2, 40); p[9] = 6
        Bytes.put32(p, 28, 777L); p[32] = 0x50; p[33] = 0x10 // ACK
        val out = PacketBuilder.tcpReset(IpPacket.parse(p)!!)!!
        assertEquals(0x04, out[33].toInt())
        assertEquals(777L, Bytes.u32(out, 24)) // seq = their ack
    }

    @Test fun icmpUnreachableV4AndV6() {
        val v4 = PacketBuilder.portUnreachable(IpPacket.parse(ipv4Udp(ByteArray(30), dstPort = 443))!!)
        assertEquals(1, v4[9].toInt())
        assertEquals(3, v4[20].toInt()); assertEquals(3, v4[21].toInt())
        assertEquals(0xFFFF, onesSum(v4, 20, v4.size - 20))
        val v6 = PacketBuilder.portUnreachable(IpPacket.parse(ipv6Udp(ByteArray(30)))!!)
        assertEquals(58, v6[6].toInt())
        assertEquals(1, v6[40].toInt()); assertEquals(4, v6[41].toInt())
        assertEquals(0xFFFF, onesSum(v6, 40, v6.size - 40, pseudo6(v6, 58, v6.size - 40)))
    }
}

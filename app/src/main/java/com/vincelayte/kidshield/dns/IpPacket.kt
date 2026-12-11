package com.vincelayte.kidshield.dns

/** Byte helpers shared by the packet and DNS code (big-endian, unsigned). */
internal object Bytes {
    fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    fun u16(b: ByteArray, o: Int) = (u8(b, o) shl 8) or u8(b, o + 1)
    fun u32(b: ByteArray, o: Int): Long = (u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()
    fun put16(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 8).toByte(); b[o + 1] = v.toByte()
    }
    fun put32(b: ByteArray, o: Int, v: Long) {
        put16(b, o, ((v ushr 16) and 0xFFFF).toInt()); put16(b, o + 2, (v and 0xFFFF).toInt())
    }
}

/**
 * Read-only view of one IPv4 or IPv6 packet from the tun interface.
 * IPv4 fragments and IPv6 extension headers are not supported (parse returns null / the
 * extension header shows up as [protocol] and the packet is ignored).
 */
class IpPacket private constructor(
    val data: ByteArray,
    val version: Int,
    val headerLength: Int,
    val protocol: Int,
    val totalLength: Int,
) {
    val addressLength get() = if (version == 4) 4 else 16
    val sourceOffset get() = if (version == 4) 12 else 8
    val destinationOffset get() = if (version == 4) 16 else 24
    val payloadLength get() = totalLength - headerLength

    fun sourcePort() = Bytes.u16(data, headerLength)
    fun destinationPort() = Bytes.u16(data, headerLength + 2)

    /** True for a well-formed UDP datagram. */
    val isUdp: Boolean
        get() {
            if (protocol != PROTO_UDP || payloadLength < 8) return false
            val len = Bytes.u16(data, headerLength + 4)
            return len in 8..payloadLength
        }

    val isTcp get() = protocol == PROTO_TCP && payloadLength >= 20

    /** UDP payload range (valid only when [isUdp]). */
    val udpPayloadOffset get() = headerLength + 8
    val udpPayloadLength get() = Bytes.u16(data, headerLength + 4) - 8

    companion object {
        const val PROTO_ICMP = 1
        const val PROTO_TCP = 6
        const val PROTO_UDP = 17
        const val PROTO_ICMPV6 = 58

        fun parse(data: ByteArray, length: Int = data.size): IpPacket? {
            if (length < 20) return null
            when ((data[0].toInt() ushr 4) and 0xF) {
                4 -> {
                    val ihl = (data[0].toInt() and 0xF) * 4
                    if (ihl < 20 || length < ihl) return null
                    val total = Bytes.u16(data, 2)
                    if (total < ihl || total > length) return null
                    // Drop fragments (MF flag or non-zero offset): DNS queries are never fragmented.
                    if (Bytes.u16(data, 6) and 0x3FFF != 0) return null
                    return IpPacket(data, 4, ihl, Bytes.u8(data, 9), total)
                }
                6 -> {
                    if (length < 40) return null
                    val total = 40 + Bytes.u16(data, 4)
                    if (total > length) return null
                    return IpPacket(data, 6, 40, Bytes.u8(data, 6), total)
                }
            }
            return null
        }
    }
}

/** Builds reply packets for the tun: the source and destination of the request are swapped. */
object PacketBuilder {
    private const val TCP_FIN = 0x01
    private const val TCP_SYN = 0x02
    private const val TCP_RST = 0x04
    private const val TCP_ACK = 0x10

    /** UDP reply to [request] carrying [payload]. */
    fun udpReply(request: IpPacket, payload: ByteArray, payloadLength: Int = payload.size): ByteArray {
        val udpLen = 8 + payloadLength
        val out = replyHeader(request, IpPacket.PROTO_UDP, udpLen)
        val o = headerLen(request.version)
        Bytes.put16(out, o, request.destinationPort())
        Bytes.put16(out, o + 2, request.sourcePort())
        Bytes.put16(out, o + 4, udpLen)
        System.arraycopy(payload, 0, out, o + 8, payloadLength)
        var sum = transportChecksum(out, request.version, IpPacket.PROTO_UDP, o, udpLen)
        if (sum == 0) sum = 0xFFFF
        Bytes.put16(out, o + 6, sum)
        return out
    }

    /**
     * TCP RST answering [request] (RFC 793 reset generation), so the client fails fast
     * instead of waiting for a timeout. Returns null if [request] is itself a RST.
     */
    fun tcpReset(request: IpPacket): ByteArray? {
        if (!request.isTcp) return null
        val d = request.data
        val t = request.headerLength
        val flags = Bytes.u8(d, t + 13)
        if (flags and TCP_RST != 0) return null
        val dataOffset = ((Bytes.u8(d, t + 12) ushr 4) and 0xF) * 4
        var segLen = (request.payloadLength - dataOffset).coerceAtLeast(0).toLong()
        if (flags and TCP_SYN != 0) segLen++
        if (flags and TCP_FIN != 0) segLen++

        val out = replyHeader(request, IpPacket.PROTO_TCP, 20)
        val o = headerLen(request.version)
        Bytes.put16(out, o, request.destinationPort())
        Bytes.put16(out, o + 2, request.sourcePort())
        if (flags and TCP_ACK != 0) {
            Bytes.put32(out, o + 4, Bytes.u32(d, t + 8))
            out[o + 13] = TCP_RST.toByte()
        } else {
            Bytes.put32(out, o + 8, (Bytes.u32(d, t + 4) + segLen) and 0xFFFFFFFFL)
            out[o + 13] = (TCP_RST or TCP_ACK).toByte()
        }
        out[o + 12] = 0x50 // data offset: 5 words
        Bytes.put16(out, o + 16, transportChecksum(out, request.version, IpPacket.PROTO_TCP, o, 20))
        return out
    }

    /** ICMP / ICMPv6 "port unreachable" quoting the request's header + first 8 payload bytes. */
    fun portUnreachable(request: IpPacket): ByteArray {
        val quoteLen = minOf(request.totalLength, request.headerLength + 8)
        val icmpLen = 8 + quoteLen
        val v4 = request.version == 4
        val proto = if (v4) IpPacket.PROTO_ICMP else IpPacket.PROTO_ICMPV6
        val out = replyHeader(request, proto, icmpLen)
        val o = headerLen(request.version)
        if (v4) { out[o] = 3; out[o + 1] = 3 } else { out[o] = 1; out[o + 1] = 4 }
        System.arraycopy(request.data, 0, out, o + 8, quoteLen)
        val sum = if (v4) finish(sum(out, o, icmpLen, 0L))
        else transportChecksum(out, 6, proto, o, icmpLen)
        Bytes.put16(out, o + 2, sum)
        return out
    }

    private fun headerLen(version: Int) = if (version == 4) 20 else 40

    private fun replyHeader(request: IpPacket, protocol: Int, payloadLen: Int): ByteArray {
        val h = headerLen(request.version)
        val out = ByteArray(h + payloadLen)
        val d = request.data
        val a = request.addressLength
        if (request.version == 4) {
            out[0] = 0x45
            Bytes.put16(out, 2, h + payloadLen)
            Bytes.put16(out, 6, 0x4000) // don't fragment
            out[8] = 64
            out[9] = protocol.toByte()
            System.arraycopy(d, request.destinationOffset, out, 12, a)
            System.arraycopy(d, request.sourceOffset, out, 16, a)
            Bytes.put16(out, 10, finish(sum(out, 0, 20, 0L)))
        } else {
            out[0] = 0x60
            Bytes.put16(out, 4, payloadLen)
            out[6] = protocol.toByte()
            out[7] = 64
            System.arraycopy(d, request.destinationOffset, out, 8, a)
            System.arraycopy(d, request.sourceOffset, out, 24, a)
        }
        return out
    }

    /** Checksum over the pseudo-header + segment at [off]..[off]+[len] of [pkt]. */
    private fun transportChecksum(pkt: ByteArray, version: Int, protocol: Int, off: Int, len: Int): Int {
        var s: Long
        if (version == 4) {
            s = sum(pkt, 12, 8, 0L)
            s += protocol + len
        } else {
            s = sum(pkt, 8, 32, 0L)
            s += (len.toLong() ushr 16) + (len and 0xFFFF) + protocol
        }
        return finish(sum(pkt, off, len, s))
    }

    private fun sum(b: ByteArray, off: Int, len: Int, initial: Long): Long {
        var s = initial
        var i = off
        val end = off + len
        while (i + 1 < end) { s += Bytes.u16(b, i); i += 2 }
        if (i < end) s += Bytes.u8(b, i) shl 8
        return s
    }

    private fun finish(sum: Long): Int {
        var s = sum
        while (s ushr 16 != 0L) s = (s and 0xFFFF) + (s ushr 16)
        return (s.inv() and 0xFFFF).toInt()
    }
}

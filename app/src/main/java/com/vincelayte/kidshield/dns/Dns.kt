package com.vincelayte.kidshield.dns

/** The single question of a DNS query, as parsed by [Dns.parseQuery]. */
class DnsQuestion(
    val id: Int,
    val flags: Int,
    /** Lower-case name without the trailing dot ("" for the root). */
    val name: String,
    val type: Int,
    val qclass: Int,
    /** Offset just past the question section, relative to the message start. */
    val questionEnd: Int,
    val additionalCount: Int,
)

/** Answer records of one type pulled out of an upstream response. */
class DnsAnswers(val records: List<ByteArray>, val minTtl: Int)

/** Minimal DNS wire-format parsing and building (RFC 1035, EDNS0 per RFC 6891). */
object Dns {
    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28
    const val TYPE_OPT = 41
    const val CLASS_IN = 1

    const val RCODE_NOERROR = 0
    const val RCODE_SERVFAIL = 2
    const val RCODE_NXDOMAIN = 3

    const val EDNS_PAYLOAD = 1232
    /** Short TTL so allow-list changes and pause/resume take effect quickly. */
    const val BLOCKED_TTL = 60

    private const val HEADER = 12
    private const val MAX_NAME = 255

    fun parseQuery(msg: ByteArray, off: Int = 0, len: Int = msg.size - off): DnsQuestion? {
        if (len < HEADER + 5) return null
        val flags = Bytes.u16(msg, off + 2)
        if (flags and 0x8000 != 0) return null            // a response, not a query
        if ((flags ushr 11) and 0xF != 0) return null      // only standard QUERY
        if (Bytes.u16(msg, off + 4) != 1) return null      // exactly one question
        val sb = StringBuilder()
        val end = readName(msg, off, len, HEADER, sb) ?: return null
        if (end + 4 > len) return null
        return DnsQuestion(
            id = Bytes.u16(msg, off),
            flags = flags,
            name = sb.toString(),
            type = Bytes.u16(msg, off + end),
            qclass = Bytes.u16(msg, off + end + 2),
            questionEnd = end + 4,
            additionalCount = Bytes.u16(msg, off + 10),
        )
    }

    /**
     * Reads a (possibly compressed) name at [pos] (relative to [base]) into [out], lower-cased.
     * Returns the position just past the name in the original location, or null if malformed.
     */
    private fun readName(msg: ByteArray, base: Int, len: Int, pos: Int, out: StringBuilder): Int? {
        var p = pos
        var end = -1
        var jumps = 0
        while (true) {
            if (p >= len) return null
            val l = Bytes.u8(msg, base + p)
            when {
                l == 0 -> return if (end >= 0) end else p + 1
                l and 0xC0 == 0xC0 -> {
                    if (p + 1 >= len || ++jumps > 16) return null
                    if (end < 0) end = p + 2
                    p = ((l and 0x3F) shl 8) or Bytes.u8(msg, base + p + 1)
                }
                l and 0xC0 != 0 -> return null
                else -> {
                    if (p + 1 + l > len) return null
                    if (out.isNotEmpty()) out.append('.')
                    for (i in 1..l) {
                        var c = msg[base + p + i].toInt() and 0xFF
                        if (c in 'A'.code..'Z'.code) c += 32
                        out.append(c.toChar())
                    }
                    if (out.length > MAX_NAME) return null
                    p += l + 1
                }
            }
        }
    }

    private fun skipName(msg: ByteArray, len: Int, pos: Int): Int? {
        var p = pos
        while (p < len) {
            val l = Bytes.u8(msg, p)
            when {
                l == 0 -> return p + 1
                l and 0xC0 == 0xC0 -> return if (p + 2 <= len) p + 2 else null
                l and 0xC0 != 0 -> return null
                else -> p += l + 1
            }
        }
        return null
    }

    /** Answer for a blocked name: A → 0.0.0.0, AAAA → ::, any other type → empty NOERROR (FR-5). */
    fun blockedResponse(query: ByteArray, off: Int, q: DnsQuestion): ByteArray = when (q.type) {
        TYPE_A -> response(query, off, q, RCODE_NOERROR, TYPE_A, listOf(ByteArray(4)), BLOCKED_TTL)
        TYPE_AAAA -> response(query, off, q, RCODE_NOERROR, TYPE_AAAA, listOf(ByteArray(16)), BLOCKED_TTL)
        else -> response(query, off, q, RCODE_NOERROR, 0, emptyList(), 0)
    }

    fun errorResponse(query: ByteArray, off: Int, q: DnsQuestion, rcode: Int): ByteArray =
        response(query, off, q, rcode, 0, emptyList(), 0)

    /** Answer [q] with [records] of [type] under the queried name (used for SafeSearch). */
    fun addressResponse(query: ByteArray, off: Int, q: DnsQuestion, type: Int, records: List<ByteArray>, ttl: Int) =
        response(query, off, q, RCODE_NOERROR, type, records, ttl)

    private fun response(
        query: ByteArray, off: Int, q: DnsQuestion, rcode: Int,
        type: Int, records: List<ByteArray>, ttl: Int,
    ): ByteArray {
        val qLen = q.questionEnd
        var size = qLen
        for (r in records) size += 12 + r.size
        val out = ByteArray(size)
        System.arraycopy(query, off, out, 0, qLen)
        // QR=1, keep RD, RA=1, rcode.
        Bytes.put16(out, 2, 0x8000 or (q.flags and 0x0100) or 0x0080 or (rcode and 0xF))
        Bytes.put16(out, 4, 1)
        Bytes.put16(out, 6, records.size)
        Bytes.put16(out, 8, 0)
        Bytes.put16(out, 10, 0)
        var p = qLen
        for (r in records) {
            Bytes.put16(out, p, 0xC000 or HEADER) // pointer to the question name
            Bytes.put16(out, p + 2, type)
            Bytes.put16(out, p + 4, CLASS_IN)
            Bytes.put32(out, p + 6, ttl.toLong())
            Bytes.put16(out, p + 10, r.size)
            System.arraycopy(r, 0, out, p + 12, r.size)
            p += 12 + r.size
        }
        return out
    }

    /**
     * Copy of the query with an EDNS0 OPT record advertising [EDNS_PAYLOAD], so the upstream
     * doesn't truncate answers (no TCP retry needed). Queries that already carry additional
     * records are passed through unchanged.
     */
    fun withEdns(query: ByteArray, off: Int, len: Int, q: DnsQuestion): ByteArray {
        if (q.additionalCount > 0) return query.copyOfRange(off, off + len)
        val out = ByteArray(len + 11)
        System.arraycopy(query, off, out, 0, len)
        Bytes.put16(out, 10, 1)
        writeOpt(out, len)
        return out
    }

    private fun writeOpt(out: ByteArray, p: Int) {
        out[p] = 0                          // root name
        Bytes.put16(out, p + 1, TYPE_OPT)
        Bytes.put16(out, p + 3, EDNS_PAYLOAD)
        // ext-rcode, version, flags (4 bytes) and rdlen (2 bytes) stay zero
    }

    /** A recursive query for [name]/[type] with EDNS0. */
    fun buildQuery(id: Int, name: String, type: Int): ByteArray {
        val labels = name.split('.').filter { it.isNotEmpty() }
        val nameLen = labels.sumOf { it.length + 1 } + 1
        val out = ByteArray(HEADER + nameLen + 4 + 11)
        Bytes.put16(out, 0, id)
        Bytes.put16(out, 2, 0x0100) // RD
        Bytes.put16(out, 4, 1)
        Bytes.put16(out, 10, 1)
        var p = HEADER
        for (l in labels) {
            out[p++] = l.length.toByte()
            for (c in l) out[p++] = c.code.toByte()
        }
        out[p++] = 0
        Bytes.put16(out, p, type); Bytes.put16(out, p + 2, CLASS_IN)
        writeOpt(out, p + 4)
        return out
    }

    fun responseId(msg: ByteArray, len: Int): Int = if (len >= 2) Bytes.u16(msg, 0) else -1

    /** Extracts the [type] records from a NOERROR response with id [expectedId]; null otherwise. */
    fun parseAnswers(msg: ByteArray, len: Int, expectedId: Int, type: Int): DnsAnswers? {
        if (len < HEADER) return null
        if (Bytes.u16(msg, 0) != expectedId) return null
        val flags = Bytes.u16(msg, 2)
        if (flags and 0x8000 == 0 || flags and 0xF != RCODE_NOERROR) return null
        val qd = Bytes.u16(msg, 4)
        val an = Bytes.u16(msg, 6)
        var p = HEADER
        repeat(qd) { p = (skipName(msg, len, p) ?: return null) + 4 }
        val out = ArrayList<ByteArray>()
        var minTtl = Int.MAX_VALUE
        repeat(an) {
            p = skipName(msg, len, p) ?: return null
            if (p + 10 > len) return null
            val t = Bytes.u16(msg, p)
            val ttl = Bytes.u32(msg, p + 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val rdlen = Bytes.u16(msg, p + 8)
            p += 10
            if (p + rdlen > len) return null
            if (t == type) {
                out.add(msg.copyOfRange(p, p + rdlen))
                minTtl = minOf(minTtl, ttl)
            }
            p += rdlen
        }
        return DnsAnswers(out, if (out.isEmpty()) 0 else minTtl)
    }
}

package com.vincelayte.kidshield.blocklist

/**
 * Memory-efficient set of domains (FR-7): one sorted, packed byte array with one domain per
 * '\n'-terminated line, plus an IntArray of line starts. Lookup is a binary search that
 * compares bytes in place, so it allocates nothing. ~470k domains ≈ 8 MB + 2 MB.
 */
class DomainSet private constructor(
    private val data: ByteArray,
    private val starts: IntArray,
) {
    val size: Int get() = starts.size

    private fun end(i: Int) = if (i + 1 < starts.size) starts[i + 1] - 1 else data.size - 1

    /** Compares entry [i] with name.substring([from]) without allocating. */
    private fun compare(i: Int, name: String, from: Int): Int {
        var a = starts[i]
        val ae = end(i)
        var b = from
        while (a < ae && b < name.length) {
            val x = data[a].toInt() and 0xFF
            val y = name[b].code
            if (x != y) return x - y
            a++; b++
        }
        return (ae - a) - (name.length - b)
    }

    /** Exact match of name.substring([from]). */
    fun contains(name: String, from: Int = 0): Boolean {
        var lo = 0
        var hi = starts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = compare(mid, name, from)
            when {
                c < 0 -> lo = mid + 1
                c > 0 -> hi = mid - 1
                else -> return true
            }
        }
        return false
    }

    /** True if [name] or any of its parent domains is in the set (FR-1). */
    fun matches(name: String): Boolean {
        if (starts.isEmpty() || name.isEmpty()) return false
        if (contains(name, 0)) return true
        var dot = name.indexOf('.')
        while (dot >= 0 && dot + 1 < name.length) {
            if (contains(name, dot + 1)) return true
            dot = name.indexOf('.', dot + 1)
        }
        return false
    }

    companion object {
        val EMPTY = DomainSet(ByteArray(0), IntArray(0))

        /**
         * Builds a set from file bytes. Canonical input (sorted, unique, valid, every line
         * ending in '\n' — what tools/build_blocklist.py writes) is used as-is without copying;
         * anything else (hosts files, unsorted lists) is normalised first.
         */
        fun from(bytes: ByteArray): DomainSet {
            if (bytes.isEmpty()) return EMPTY
            return scanCanonical(bytes) ?: scanCanonical(canonicalize(bytes)) ?: EMPTY
        }

        /** Like [from], also returning the canonical bytes that back the set (to save to disk). */
        fun fromWithBytes(bytes: ByteArray): Pair<DomainSet, ByteArray> {
            if (bytes.isEmpty()) return EMPTY to bytes
            scanCanonical(bytes)?.let { return it to bytes }
            val canonical = canonicalize(bytes)
            return (scanCanonical(canonical) ?: EMPTY) to canonical
        }

        private fun scanCanonical(bytes: ByteArray): DomainSet? {
            if (bytes.isEmpty()) return EMPTY
            if (bytes[bytes.size - 1] != '\n'.code.toByte()) return null
            var count = 0
            for (b in bytes) if (b == '\n'.code.toByte()) count++
            val starts = IntArray(count)
            var s = 0
            var idx = 0
            var prevStart = -1
            var prevEnd = -1
            for (p in bytes.indices) {
                if (bytes[p] != '\n'.code.toByte()) continue
                if (!validRange(bytes, s, p)) return null
                if (prevStart >= 0 && compareRanges(bytes, prevStart, prevEnd, s, p) >= 0) return null
                starts[idx++] = s
                prevStart = s; prevEnd = p
                s = p + 1
            }
            return DomainSet(bytes, starts)
        }

        private fun compareRanges(b: ByteArray, s1: Int, e1: Int, s2: Int, e2: Int): Int {
            var i = s1
            var j = s2
            while (i < e1 && j < e2) {
                val x = b[i].toInt() and 0xFF
                val y = b[j].toInt() and 0xFF
                if (x != y) return x - y
                i++; j++
            }
            return (e1 - i) - (e2 - j)
        }

        private fun validRange(b: ByteArray, s: Int, e: Int): Boolean {
            if (e - s < 3 || e - s > 253) return false
            var dots = 0
            var prev = '.'.code
            for (i in s until e) {
                val c = b[i].toInt() and 0xFF
                val ok = c in 'a'.code..'z'.code || c in '0'.code..'9'.code || c == '-'.code || c == '_'.code || c == '.'.code
                if (!ok) return false
                if (c == '.'.code) { if (prev == '.'.code) return false; dots++ }
                prev = c
            }
            return dots > 0 && prev != '.'.code
        }

        /**
         * Normalises a domain list in any common format (plain domains, hosts file,
         * "*.domain", "||domain^") into canonical bytes: lower-case, unique, byte-sorted,
         * one per line. Invalid lines are skipped.
         */
        fun canonicalize(input: ByteArray): ByteArray {
            val text = String(input, Charsets.ISO_8859_1)
            val set = HashSet<String>()
            var pos = 0
            while (pos < text.length) {
                var nl = text.indexOf('\n', pos)
                if (nl < 0) nl = text.length
                normalizeLine(text.substring(pos, nl))?.let { set.add(it) }
                pos = nl + 1
            }
            val sorted = set.toTypedArray()
            sorted.sort() // ASCII-only, so String order == byte order
            val sb = StringBuilder(sorted.sumOf { it.length + 1 })
            for (d in sorted) sb.append(d).append('\n')
            return sb.toString().toByteArray(Charsets.ISO_8859_1)
        }

        /** Normalises one list line or user-entered domain; null if it isn't a valid domain. */
        fun normalizeLine(raw: String): String? {
            var line = raw
            val hash = line.indexOf('#')
            if (hash >= 0) line = line.substring(0, hash)
            line = line.trim().lowercase()
            if (line.isEmpty() || line.startsWith("!")) return null
            val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
            line = when {
                parts.size >= 2 && parts[0] in HOST_PREFIXES -> parts[1]
                parts.size == 1 -> parts[0]
                else -> return null
            }
            if (line.startsWith("||")) line = line.removePrefix("||").removeSuffix("^")
            line = line.removePrefix("*.").removePrefix("http://").removePrefix("https://")
            line = line.substringBefore('/').trimEnd('.')
            if (line in SKIP) return null
            val bytes = line.toByteArray(Charsets.ISO_8859_1)
            if (line.any { it.code > 127 }) return null // IDNs must be given in punycode
            return if (validRange(bytes, 0, bytes.size)) line else null
        }

        private val HOST_PREFIXES = setOf("0.0.0.0", "127.0.0.1", "::", "::1")
        private val SKIP = setOf("localhost", "localhost.localdomain", "broadcasthost", "0.0.0.0")
    }
}

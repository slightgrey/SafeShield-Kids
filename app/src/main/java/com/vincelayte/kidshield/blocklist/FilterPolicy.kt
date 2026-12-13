package com.vincelayte.kidshield.blocklist

/** What to do with one DNS question. */
sealed interface Verdict {
    data object Forward : Verdict
    data object Block : Verdict
    /** Blocked by the optional ad list (counted separately). */
    data object BlockAd : Verdict
    data object NxDomain : Verdict
    data class Rewrite(val target: String) : Verdict
}

/** Immutable snapshot of all filtering rules; swapped atomically when anything changes. */
class FilterPolicy(
    val main: DomainSet,
    val customBlock: Set<String>,
    val allow: Set<String>,
    val safeSearch: SafeSearch,
    /** Ad/tracker list; [DomainSet.EMPTY] while ad blocking is off. */
    val ads: DomainSet = DomainSet.EMPTY,
    /** YouTube Restricted Mode; search engines always keep SafeSearch. */
    val restrictYouTube: Boolean = true,
) {
    fun decide(name: String, paused: Boolean = false): Verdict {
        if (name.isEmpty() || name.indexOf('.') < 0 && name !in BuiltinLists.ADULT_TLDS) return Verdict.Forward
        if (name == BuiltinLists.FIREFOX_CANARY) return Verdict.NxDomain
        if (paused) return Verdict.Forward
        // Allow list wins over every block rule (FR-4); SafeSearch still applies.
        if (!matchesAny(allow, name)) {
            if (name.substringAfterLast('.') in BuiltinLists.ADULT_TLDS) return Verdict.Block
            if (matchesAny(BuiltinLists.DOH_DOMAINS, name)) return Verdict.Block
            if (matchesAny(customBlock, name)) return Verdict.Block
            if (main.matches(name)) return Verdict.Block
            if (ads.size > 0 && ads.matches(name)) return Verdict.BlockAd
        }
        return safeSearch.target(name, restrictYouTube)?.let { Verdict.Rewrite(it) } ?: Verdict.Forward
    }

    companion object {
        /** True if [name] or a parent domain of it is in [set]. */
        fun matchesAny(set: Set<String>, name: String): Boolean {
            if (set.isEmpty()) return false
            if (name in set) return true
            var dot = name.indexOf('.')
            while (dot >= 0) {
                if (name.substring(dot + 1) in set) return true
                dot = name.indexOf('.', dot + 1)
            }
            return false
        }
    }
}

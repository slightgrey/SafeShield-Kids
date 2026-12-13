package com.vincelayte.kidshield.blocklist

/**
 * SafeSearch / restricted-mode rewriting (FR-2): maps a search or video host to the provider's
 * safe host. The filter answers the original name with the safe host's addresses.
 */
class SafeSearch(googleDomains: Collection<String>) {
    private val google: Set<String> = googleDomains.map { it.lowercase() }.toHashSet()

    /** The safe host for [name], or null to leave it alone. [restrictYouTube] off leaves YouTube alone. */
    fun target(name: String, restrictYouTube: Boolean = true): String? {
        FIXED[name]?.let { return if (it == YOUTUBE_SAFE && !restrictYouTube) null else it }
        val bare = if (name.startsWith("www.")) name.substring(4) else name
        return if (bare in google) GOOGLE_SAFE else null
    }

    companion object {
        const val GOOGLE_SAFE = "forcesafesearch.google.com"
        const val BING_SAFE = "strict.bing.com"
        const val DDG_SAFE = "safe.duckduckgo.com"
        const val YOUTUBE_SAFE = "restrictmoderate.youtube.com"

        private val FIXED: Map<String, String> = buildMap {
            listOf("bing.com", "www.bing.com").forEach { put(it, BING_SAFE) }
            listOf("duckduckgo.com", "www.duckduckgo.com", "start.duckduckgo.com", "html.duckduckgo.com")
                .forEach { put(it, DDG_SAFE) }
            listOf(
                "youtube.com", "www.youtube.com", "m.youtube.com",
                "youtubei.googleapis.com", "youtube.googleapis.com", "www.youtube-nocookie.com",
            ).forEach { put(it, YOUTUBE_SAFE) }
        }
    }
}

package com.vincelayte.kidshield.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import com.vincelayte.kidshield.data.Device
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.dns.Dns
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Upstream resolvers the parent can choose from (FR-20). The [family] ones block adult sites themselves;
 * with the others only SafeShield Kids' own blocklist and SafeSearch apply.
 */
enum class UpstreamProvider(
    val key: String,
    val label: String,
    val servers: List<String>,
    val family: Boolean,
    /** Answers YouTube with its Restricted Mode address, whatever our own YouTube switch says. */
    val restrictsYouTube: Boolean = false,
) {
    CLOUDFLARE("cloudflare", "Cloudflare for Families", listOf("1.1.1.3", "1.0.0.3"), family = true),
    CLEANBROWSING("cleanbrowsing", "CleanBrowsing Family", listOf("185.228.168.168", "185.228.169.168"),
        family = true, restrictsYouTube = true),
    ADGUARD("adguard", "AdGuard Family", listOf("94.140.14.15", "94.140.15.16"), family = true, restrictsYouTube = true),
    GOOGLE("google", "Google DNS (normal)", listOf("8.8.8.8", "8.8.4.4"), family = false),
    CLOUDFLARE_NORMAL("cloudflare_normal", "Cloudflare DNS (normal)", listOf("1.1.1.1", "1.0.0.1"), family = false),
    NETWORK("network", "Off (use the network's own DNS)", emptyList(), family = false);

    companion object {
        fun byKey(key: String) = entries.firstOrNull { it.key == key } ?: CLOUDFLARE

        /**
         * Chosen provider's servers, then one server of each other provider of the same kind (family or
         * normal). While YouTube isn't restricted, backups that would restrict it are left out.
         * Empty for [NETWORK].
         */
        fun order(key: String, youtubeRestricted: Boolean): List<String> {
            val chosen = byKey(key)
            if (chosen == NETWORK) return emptyList()
            return chosen.servers + entries.filter {
                it != chosen && it != NETWORK && it.family == chosen.family && (youtubeRestricted || !it.restrictsYouTube)
            }.map { it.servers.first() }
        }
    }
}

/**
 * Sends DNS queries upstream over sockets that bypass the VPN (PRD §6): the chosen resolvers
 * first (protect()ed sockets), then — when outbound DNS to them is blocked, e.g. school or
 * hotel Wi-Fi — the underlying network's own resolvers (socket bound to that network).
 * With [UpstreamProvider.NETWORK] only the network's own resolvers are used.
 */
class UpstreamResolver(private val vpn: VpnService) {
    private val cm = vpn.getSystemService(ConnectivityManager::class.java)

    @Volatile private var chosenKey = ""
    @Volatile private var chosen: List<InetAddress> = emptyList()
    @Volatile private var preferred = 0
    @Volatile private var chosenDownUntil = 0L
    @Volatile private var networkDns: List<Pair<InetAddress, Network>> = emptyList()
    @Volatile private var networkDnsAt = 0L
    /** The network resolver that answered last; tried first so a dead one doesn't delay every lookup. */
    @Volatile private var networkGood: Pair<InetAddress, Network>? = null

    fun resolve(query: ByteArray): ByteArray? {
        val id = Dns.responseId(query, query.size)
        val now = Device.elapsed()
        if (!networkOnly && now >= chosenDownUntil) {
            val servers = chosenServers()
            for (k in servers.indices) {
                val idx = (preferred + k) % servers.size
                exchange(servers[idx], null, query, id, CHOSEN_TIMEOUT_MS)?.let {
                    preferred = idx
                    return it
                }
            }
            chosenDownUntil = Device.elapsed() + CHOSEN_BACKOFF_MS
        }
        val good = networkGood
        for (entry in networkServers().sortedByDescending { it == good }) {
            exchange(entry.first, entry.second, query, id, NETWORK_TIMEOUT_MS)?.let {
                networkGood = entry
                return it
            }
        }
        return null
    }

    /** True while the chosen resolvers are unreachable and the network's DNS is used instead. */
    val usingNetworkFallback get() = !networkOnly && Device.elapsed() < chosenDownUntil

    private val networkOnly get() = UpstreamProvider.byKey(Prefs.upstream) == UpstreamProvider.NETWORK

    fun onNetworkChanged() {
        chosenDownUntil = 0L
        networkDnsAt = 0L
        networkGood = null
    }

    private fun chosenServers(): List<InetAddress> {
        val restricted = Prefs.youtubeRestricted
        val key = "${Prefs.upstream}|$restricted"
        if (key != chosenKey || chosen.isEmpty()) {
            chosen = UpstreamProvider.order(Prefs.upstream, restricted).map { InetAddress.getByName(it) }
            chosenKey = key
            preferred = 0
        }
        return chosen
    }

    @Suppress("DEPRECATION") // allNetworks: fine for enumerating non-VPN networks
    private fun networkServers(): List<Pair<InetAddress, Network>> {
        val now = Device.elapsed()
        if (now - networkDnsAt < 30_000 && networkDns.isNotEmpty()) return networkDns
        val found = ArrayList<Triple<InetAddress, Network, Int>>()
        try {
            for (n in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                val lp = cm.getLinkProperties(n) ?: continue
                // Working networks first, and Wi-Fi before mobile data, so an idle network doesn't add timeouts.
                val rank = (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 0 else 2) +
                    (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) 0 else 1)
                for (a in lp.dnsServers) {
                    val host = a.hostAddress ?: continue
                    if (host == FilterVpnService.DNS_V4 || host.startsWith("fd00:")) continue
                    found.add(Triple(a, n, rank))
                }
            }
        } catch (_: SecurityException) {
        }
        val out = found.sortedBy { it.third }.map { it.first to it.second }
        networkDns = out
        networkDnsAt = now
        return out
    }

    private fun exchange(server: InetAddress, network: Network?, query: ByteArray, id: Int, timeoutMs: Int): ByteArray? {
        try {
            DatagramSocket().use { s ->
                if (network != null) network.bindSocket(s) else if (!vpn.protect(s)) return null
                s.soTimeout = timeoutMs
                s.send(DatagramPacket(query, query.size, server, 53))
                val buf = ByteArray(4096)
                val deadline = Device.elapsed() + timeoutMs
                while (true) {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    if (p.address == server && Dns.responseId(buf, p.length) == id) return buf.copyOf(p.length)
                    val left = deadline - Device.elapsed()
                    if (left <= 0) return null
                    s.soTimeout = left.toInt()
                }
            }
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
    }

    companion object {
        private const val CHOSEN_TIMEOUT_MS = 1500
        private const val NETWORK_TIMEOUT_MS = 2000
        private const val CHOSEN_BACKOFF_MS = 60_000L
    }
}

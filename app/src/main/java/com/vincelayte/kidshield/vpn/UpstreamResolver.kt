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

/** Family-safe upstream resolvers the parent can choose from (FR-20). */
enum class UpstreamProvider(val key: String, val label: String, val servers: List<String>) {
    CLOUDFLARE("cloudflare", "Cloudflare for Families", listOf("1.1.1.3", "1.0.0.3")),
    CLEANBROWSING("cleanbrowsing", "CleanBrowsing Family", listOf("185.228.168.168", "185.228.169.168")),
    ADGUARD("adguard", "AdGuard Family", listOf("94.140.14.15", "94.140.15.16"));

    companion object {
        fun byKey(key: String) = entries.firstOrNull { it.key == key } ?: CLOUDFLARE

        /** Chosen provider's servers, then one server of each other provider. */
        fun order(key: String): List<String> {
            val chosen = byKey(key)
            return chosen.servers + entries.filter { it != chosen }.map { it.servers.first() }
        }
    }
}

/**
 * Sends DNS queries upstream over sockets that bypass the VPN (PRD §6): the family resolvers
 * first (protect()ed sockets), then — when outbound DNS to them is blocked, e.g. school or
 * hotel Wi-Fi — the underlying network's own resolvers (socket bound to that network).
 */
class UpstreamResolver(private val vpn: VpnService) {
    private val cm = vpn.getSystemService(ConnectivityManager::class.java)

    @Volatile private var familyKey = ""
    @Volatile private var family: List<InetAddress> = emptyList()
    @Volatile private var preferred = 0
    @Volatile private var familyDownUntil = 0L
    @Volatile private var networkDns: List<Pair<InetAddress, Network>> = emptyList()
    @Volatile private var networkDnsAt = 0L

    fun resolve(query: ByteArray): ByteArray? {
        val id = Dns.responseId(query, query.size)
        val now = Device.elapsed()
        if (now >= familyDownUntil) {
            val servers = familyServers()
            for (k in servers.indices) {
                val idx = (preferred + k) % servers.size
                exchange(servers[idx], null, query, id, FAMILY_TIMEOUT_MS)?.let {
                    preferred = idx
                    return it
                }
            }
            familyDownUntil = Device.elapsed() + FAMILY_BACKOFF_MS
        }
        for ((server, network) in networkServers()) {
            exchange(server, network, query, id, NETWORK_TIMEOUT_MS)?.let { return it }
        }
        return null
    }

    /** True while the family resolvers are unreachable and the network's DNS is used instead. */
    val usingNetworkFallback get() = Device.elapsed() < familyDownUntil

    fun onNetworkChanged() {
        familyDownUntil = 0L
        networkDnsAt = 0L
    }

    private fun familyServers(): List<InetAddress> {
        val key = Prefs.upstream
        if (key != familyKey || family.isEmpty()) {
            family = UpstreamProvider.order(key).map { InetAddress.getByName(it) }
            familyKey = key
            preferred = 0
        }
        return family
    }

    @Suppress("DEPRECATION") // allNetworks: fine for enumerating non-VPN networks
    private fun networkServers(): List<Pair<InetAddress, Network>> {
        val now = Device.elapsed()
        if (now - networkDnsAt < 30_000 && networkDns.isNotEmpty()) return networkDns
        val out = ArrayList<Pair<InetAddress, Network>>()
        try {
            for (n in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                val lp = cm.getLinkProperties(n) ?: continue
                for (a in lp.dnsServers) {
                    val host = a.hostAddress ?: continue
                    if (host == FilterVpnService.DNS_V4 || host.startsWith("fd00:")) continue
                    out.add(a to n)
                }
            }
        } catch (_: SecurityException) {
        }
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
        private const val FAMILY_TIMEOUT_MS = 1500
        private const val NETWORK_TIMEOUT_MS = 2000
        private const val FAMILY_BACKOFF_MS = 60_000L
    }
}

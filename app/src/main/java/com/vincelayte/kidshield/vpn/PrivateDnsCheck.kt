package com.vincelayte.kidshield.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

/**
 * FR-25: detects "Private DNS = hostname" (strict DNS-over-TLS) on the real network, which
 * either bypasses the filter or breaks DNS. "Automatic" is fine (it falls back after our RST).
 */
object PrivateDnsCheck {
    /** The strict Private DNS hostname, or null if Off/Automatic (or Android < 9). */
    @Suppress("DEPRECATION")
    fun strictHostname(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return try {
            cm.allNetworks.firstNotNullOfOrNull { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@firstNotNullOfOrNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstNotNullOfOrNull null
                cm.getLinkProperties(n)?.privateDnsServerName
            }
        } catch (_: Exception) {
            null
        }
    }
}

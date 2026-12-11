package com.vincelayte.kidshield.vpn

import com.vincelayte.kidshield.blocklist.SafeSearch
import com.vincelayte.kidshield.data.Pause
import java.net.InetAddress

/**
 * Built-in self-test (FR-23). Resolves through the system resolver — i.e. through the VPN,
 * exactly like other apps — and checks blocking, normal resolution and SafeSearch.
 * Must run off the main thread.
 */
object SelfTest {
    const val BLOCKED_TEST_DOMAIN = "blocked.kidshield.test"
    private const val ALLOWED_TEST_DOMAIN = "example.com"

    class Result(val passed: Boolean, val lines: List<String>)

    fun run(): Result {
        val lines = ArrayList<String>()
        var ok = true
        fun check(pass: Boolean, label: String, detail: String) {
            lines += (if (pass) "✔ " else "✘ ") + label + if (detail.isNotEmpty()) " — $detail" else ""
            if (!pass) ok = false
        }

        check(VpnState.isRunning, "Protection running", VpnState.status.label)
        if (Pause.isPaused()) check(false, "Not paused", "paused for ${Pause.remainingMinutes()} more min")

        val blocked = lookup(BLOCKED_TEST_DOMAIN)
        check(
            blocked != null && blocked.isNotEmpty() && blocked.all { it.isAnyLocalAddress },
            "Test site is blocked",
            blocked?.joinToString { it.hostAddress ?: "" } ?: "did not resolve",
        )

        val allowed = lookup(ALLOWED_TEST_DOMAIN)
        check(
            allowed != null && allowed.isNotEmpty() && allowed.none { it.isAnyLocalAddress },
            "Normal sites work",
            allowed?.firstOrNull()?.hostAddress ?: "did not resolve",
        )

        val google = lookup("www.google.com")?.map { it.hostAddress }?.toSet()
        val safe = lookup(SafeSearch.GOOGLE_SAFE)?.map { it.hostAddress }?.toSet()
        check(
            google != null && safe != null && google.isNotEmpty() && google.intersect(safe).isNotEmpty(),
            "Google SafeSearch enforced",
            google?.joinToString() ?: "did not resolve",
        )
        return Result(ok, lines)
    }

    private fun lookup(host: String): List<InetAddress>? = try {
        InetAddress.getAllByName(host).toList()
    } catch (_: Exception) {
        null
    }
}

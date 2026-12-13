package com.vincelayte.kidshield.blocklist

/** Lists compiled into the app (PRD §6, FR-3). */
object BuiltinLists {
    /**
     * Firefox's canary domain: an NXDOMAIN answer tells Firefox to keep DNS-over-HTTPS off
     * by default. Must be NXDOMAIN, not 0.0.0.0.
     */
    const val FIREFOX_CANARY = "use-application-dns.net"

    /** Top-level domains that are adult-only. */
    val ADULT_TLDS = setOf("xxx", "porn", "adult", "sex")

    /** DNS-over-HTTPS / DNS-over-TLS hostnames (FR-3); subdomains are blocked too. */
    val DOH_DOMAINS = setOf(
        "dns.google", "dns.google.com", "dns64.dns.google", "8888.google",
        "cloudflare-dns.com", "one.one.one.one", "1dot1dot1dot1.cloudflare-dns.com",
        "dns.quad9.net", "dns9.quad9.net", "dns10.quad9.net", "dns11.quad9.net", "dns12.quad9.net",
        "doh.opendns.com", "dns.opendns.com", "doh.familyshield.opendns.com", "doh.umbrella.com",
        "dns.adguard.com", "dns.adguard-dns.com", "unfiltered.adguard-dns.com", "dns-unfiltered.adguard.com",
        "doh.cleanbrowsing.org",
        "dns.nextdns.io", "nextdns.io",
        "dns.controld.com", "freedns.controld.com",
        "doh.mullvad.net", "dns.mullvad.net",
        "dns.sb", "doh.dns.sb", "doh.sb",
        "doh.libredns.gr", "doh.pub", "dns.alidns.com", "doh.360.cn",
        "dns.twnic.tw", "doh.xfinity.com", "dns.decloudus.com",
        "dns0.eu", "zero.dns0.eu", "kids.dns0.eu",
        "doh.applied-privacy.net", "dns.digitale-gesellschaft.ch", "dns.switch.ch",
        "doh.ffmuc.net", "dnsforge.de", "doh.crypto.sx", "dns.rubyfish.cn",
        "chromium.dns.nextdns.io", "anycast.dns.nextdns.io",
        "mask.icloud.com", "mask-h2.icloud.com",
    )

    /**
     * Public resolver IPs routed into the tun (PRD §6). Plain DNS (UDP/53) to them is answered
     * by the filter; everything else (DoH on 443, DoT on 853) is rejected.
     * The family resolvers are deliberately absent. Our own lookups to the normal ones (Google,
     * Cloudflare) still work when a parent picks them: the upstream sockets are protect()ed from the tun.
     */
    val ROUTED_V4 = listOf(
        "8.8.8.8/32", "8.8.4.4/32",                                   // Google
        "1.1.1.1/32", "1.0.0.1/32", "1.1.1.2/32", "1.0.0.2/32",      // Cloudflare
        "162.159.36.1/32", "162.159.46.1/32",
        "9.9.9.9/32", "149.112.112.112/32", "9.9.9.10/32", "149.112.112.10/32",
        "9.9.9.11/32", "149.112.112.11/32",                          // Quad9
        "208.67.222.222/32", "208.67.220.220/32", "208.67.222.2/32", "208.67.220.2/32", // OpenDNS
        "94.140.14.14/32", "94.140.15.15/32", "94.140.14.140/32", "94.140.14.141/32", // AdGuard
        "45.90.28.0/24", "45.90.30.0/24",                            // NextDNS
        "76.76.2.0/24", "76.76.10.0/24",                             // Control D
        "194.242.2.2/32", "194.242.2.3/32", "194.242.2.4/32", "194.242.2.9/32", // Mullvad
        "185.222.222.222/32", "45.11.45.11/32",                      // dns.sb
        "8.26.56.26/32", "8.20.247.20/32",                           // Comodo
        "64.6.64.6/32", "64.6.65.6/32",                              // Verisign
        "77.88.8.8/32", "77.88.8.1/32",                              // Yandex
        "223.5.5.5/32", "223.6.6.6/32", "119.29.29.29/32", "1.12.12.12/32", "120.53.53.53/32",
        "4.2.2.1/32", "4.2.2.2/32", "4.2.2.3/32", "4.2.2.4/32",       // Level3
    )

    val ROUTED_V6 = listOf(
        "2001:4860:4860::8888/128", "2001:4860:4860::8844/128",
        "2606:4700:4700::1111/128", "2606:4700:4700::1001/128",
        "2606:4700:4700::1112/128", "2606:4700:4700::1002/128",
        "2620:fe::fe/128", "2620:fe::9/128", "2620:fe::10/128", "2620:fe::fe:10/128",
        "2620:fe::11/128", "2620:fe::fe:11/128",
        "2620:119:35::35/128", "2620:119:53::53/128",
        "2a10:50c0::ad1:ff/128", "2a10:50c0::ad2:ff/128", "2a10:50c0::1:ff/128", "2a10:50c0::2:ff/128",
        "2a07:a8c0::/32", "2a07:a8c1::/32",
        "2a07:e340::2/128", "2a07:e340::3/128", "2a07:e340::4/128", "2a07:e340::9/128",
        "2a09::/128", "2a11::/128",
    )
}

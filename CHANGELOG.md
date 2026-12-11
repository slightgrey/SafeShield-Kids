# Changelog

Versions follow [Semantic Versioning](https://semver.org/). Each release is tagged `vX.Y.Z` on GitHub and ships `KidShield-vX.Y.Z.apk` and `blocklist.txt`. `versionCode` goes up by 1 for every release.

## 1.0.1 — 2026-12-11

- Setup step "Keep KidShield running": the button now opens Android's **App battery usage** page (Allow background usage). On HyperOS it used to open a battery-usage page with only Force stop and Uninstall.
- The step now shows the battery state correctly: an active device admin counts as unrestricted, as Android's own page shows it.
- Updated Xiaomi instructions for HyperOS 4 (no more "Battery saver → No restrictions"; turn off "Pause app activity if unused").

## 1.0.0 — 2026-12-11

First release.

- Blocks about 467,000 adult domains (StevenBlack porn + OISD NSFW) through an on-device DNS filter (local VPN, DNS only).
- Forces SafeSearch on Google, Bing, DuckDuckGo and YouTube.
- Blocks DoH servers and routes public DNS servers through the filter; Cloudflare for Families as the upstream.
- Parent PIN with lockout, 8-step setup wizard with self-test, hidden icon, reopen with `*#*#5437#*#*`, the VPN settings gear or the notification.
- Starts on boot and after updates; restarts within seconds after a crash.
- Device admin against uninstall; optional Device Owner mode.
- Weekly blocklist update from the latest GitHub release.

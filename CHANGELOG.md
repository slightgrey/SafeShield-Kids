# Changelog

Versions follow [Semantic Versioning](https://semver.org/). Each release is tagged `vX.Y.Z` on GitHub and ships `SafeShield-Kids-vX.Y.Z.apk` (`KidShield-vX.Y.Z.apk` up to 1.1.0), `blocklist.txt` and (from 1.1.0) `adblock.txt`. `versionCode` goes up by 1 for every release.

## 1.3.0 — 2026-12-13

- **YouTube comments can be shown.** New switch in Settings: YouTube Restricted Mode. It stays on by default, as before; turn it off to see comments. Google, Bing and DuckDuckGo keep SafeSearch either way.
- **Normal DNS.** Settings → DNS now also offers Google DNS, Cloudflare DNS, or Off (the network's own DNS). The blocklist still applies with all of them; the family services add a second adult-site filter. CleanBrowsing and AdGuard Family restrict YouTube by themselves.
- A DNS change now takes effect right away.

## 1.2.1 — 2026-12-11

- Fixed: 1.2.0 crashed whenever a screen opened (Android 17), so the app couldn't be opened. Filtering kept working. 1.2.0 was withdrawn; update straight from 1.1.0 to 1.2.1.

## 1.2.0 — 2026-12-11 (withdrawn)

- **KidShield is now SafeShield Kids.** The name KidShield was already taken. The GitHub repo moved to [slightgrey/SafeShield-Kids](https://github.com/slightgrey/SafeShield-Kids); old links redirect. The package name (`com.vincelayte.kidshield`) is unchanged, so 1.2.0 installs over earlier versions and keeps the PIN and settings.
- Fixed: the screen could flicker when the app opened, and the dashboard could jump while it refreshed.
- The in-app updater looks for `SafeShield-Kids-*.apk`. 1.2.x releases also carry the APK as `KidShield-vX.Y.Z.apk` so that 1.1.0 can find it.

## 1.1.0 — 2026-12-11

- **Ad blocking (optional, off by default).** Turn it on in Settings or at the end of setup. It blocks about 105,000 ad and tracking domains (StevenBlack unified hosts + OISD small): ads in many games and apps, and on websites. It can't block YouTube ads, rewarded ads in games stop giving rewards, and sponsored links in Google search may not open. The ad list updates weekly with the blocklist.
- **In-app updates.** Parents can check for and install new versions from the new **About & updates** screen. The APK is downloaded from GitHub, its SHA-256 must match the checksum GitHub publishes, and Android asks to confirm. KidShield also checks weekly and shows a notification when a new version is out.
- **Credits** for the blocklists and DNS services, with links to the source code and website.
- **New look:** a green header with a status pill, cards, number tiles on the dashboard, rounded buttons, and a step progress bar in setup. Follows the phone's light or dark mode.
- The dashboard shows ads blocked today when ad blocking is on.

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

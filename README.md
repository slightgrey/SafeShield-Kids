<p align="center"><img src="fastlane/metadata/android/en-US/images/featureGraphic.png" alt="KidShield" width="720"></p>

# KidShield

KidShield blocks adult websites on your child's Android phone and forces SafeSearch on Google, Bing, DuckDuckGo and YouTube. Everything runs on the phone. There's no account, no subscription and no cloud service, and it doesn't keep browsing history.

**[Download the latest APK](https://github.com/slightgrey/KidShield/releases/latest)** · [App page](https://android.vincelayte.me/app/kidshield/) · [Setup guide](INSTALL.md)

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Dashboard: protection active, blocklist, tamper protection" width="240">
  &nbsp;
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Settings: pause, block and allow lists, family DNS" width="240">
  &nbsp;
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Parent PIN screen" width="240">
</p>

## Features

- **Blocks about 467,000 adult domains** in every browser and app, on Wi-Fi and mobile data (StevenBlack + OISD NSFW lists).
- **Forces SafeSearch** on Google (all country domains), Bing, DuckDuckGo and YouTube.
- **Closes common loopholes:**
  - blocks secure-DNS (DoH) servers;
  - sends lookups for public DNS servers (8.8.8.8, 1.1.1.1 and others) through the filter;
  - turns off Firefox's automatic secure DNS.
- **Family DNS as a second layer:** Cloudflare for Families by default, or CleanBrowsing or AdGuard Family.
- **Hard to switch off:**
  - starts on boot and after updates, and restarts within seconds after a crash;
  - device admin blocks uninstalling;
  - optional Device Owner mode.
- **Parent PIN** with a lockout after 5 wrong tries. The icon can be hidden. To reopen the app, dial `*#*#5437#*#*`, tap the gear next to KidShield in VPN settings, or tap the notification.
- **Guided setup** with a self-test, including the extra steps Xiaomi, Redmi and POCO phones need.
- **Your own lists:** block or allow extra sites, or pause for 15 minutes or an hour. The blocklist updates itself every week.

## Install

Read **[INSTALL.md](INSTALL.md)**. Setup takes about 10 minutes on the child's phone. Two things matter most:

- Turn **Always-on VPN** on, but leave **Block connections without VPN** off. KidShield only filters DNS, so that setting would cut off the whole internet.
- On Xiaomi, Redmi and POCO phones, lock Settings with **App lock**. HyperOS lets anyone tap Force stop, even on a device admin app.

Android 8.0 or newer. The APK isn't on Google Play, so Android will show an "unknown app" warning.

## How it works

KidShield uses Android's `VpnService`, but it isn't a real VPN. The tunnel only covers DNS: a private DNS address, plus the well-known public DNS and DoH server addresses. All other traffic goes out normally, which keeps it fast and light on battery.

For each lookup, KidShield does one of the following:
- **Blocked name:** answers `0.0.0.0` / `::`.
- **Search engine:** answers with the SafeSearch address (for example `forcesafesearch.google.com`).
- **Anything else:** forwards the query to a family-safe resolver. If no family resolver can be reached, it falls back to the network's own DNS.

The list is kept in a packed, sorted byte array, about 10 MB in memory with fast binary search.

**Limits:**
- It blocks whole sites by name, so adult content inside mixed sites (Reddit, X) isn't filtered.
- A child who knows Android well can turn the VPN off in Settings unless Family Link or Device Owner prevents it.
- If KidShield is stopped, the internet keeps working unfiltered.

Details are in [PRD.md](PRD.md).

## Building

```
./gradlew assembleDebug        # debug build (screenshots allowed)
./gradlew testDebugUnitTest    # unit tests
./gradlew assembleRelease      # needs keystore.properties (not in git)
```

Requires JDK 17+ (Android Studio's bundled JBR works). To rebuild the bundled blocklist, run `python tools/build_blocklist.py`.

## Releases

Each release is tagged `vX.Y.Z` and must attach:
- `KidShield-vX.Y.Z.apk`
- `blocklist.txt`, because the app's weekly update downloads it from the latest release.

Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## Licence

MIT, see [LICENSE](LICENSE). The bundled blocklist comes from StevenBlack/hosts (MIT) and OISD (GPL-3.0); see [NOTICE.txt](app/src/main/assets/NOTICE.txt).

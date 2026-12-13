<p align="center"><img src="fastlane/metadata/android/en-US/images/featureGraphic.png" alt="SafeShield Kids" width="720"></p>

# SafeShield Kids

SafeShield Kids blocks adult websites on your child's Android phone and forces SafeSearch on Google, Bing, DuckDuckGo and YouTube. Everything runs on the phone. There's no account, no subscription and no cloud service, and it doesn't keep browsing history.

*Formerly KidShield: renamed in 1.2.0. The package name is still `com.vincelayte.kidshield`, so existing installs update in place.*

**[Download the latest APK](https://github.com/slightgrey/SafeShield-Kids/releases/latest)** · [App page](https://android.vincelayte.me/app/safeshield-kids/) · [Setup guide](INSTALL.md) · [Blog post: how it works](https://blog.vincelayte.me/safeshield-kids-block-adult-websites-android/)

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Dashboard: protection active, sites and ads blocked today, YouTube Restricted Mode and DNS" width="150">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Settings: pause protection, ad blocking and YouTube Restricted Mode" width="150">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Settings: DNS choices, from family services to normal DNS or off" width="150">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="About: in-app updates and credits" width="150">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Setup wizard: self-test passed, optional ad blocking" width="150">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Parent PIN screen" width="150">
</p>

## Features

- **Blocks about 469,000 adult domains** in every browser and app, on Wi-Fi and mobile data (StevenBlack + OISD NSFW lists).
- **Forces SafeSearch** on Google (all country domains), Bing and DuckDuckGo, and Restricted Mode on YouTube. Restricted Mode also hides comments; parents can turn it off.
- **Closes common loopholes:**
  - blocks secure-DNS (DoH) servers;
  - sends lookups for public DNS servers (8.8.8.8, 1.1.1.1 and others) through the filter;
  - turns off Firefox's automatic secure DNS.
- **Family DNS as a second layer:** Cloudflare for Families by default, or CleanBrowsing or AdGuard Family. Parents who find that too strict can choose normal Google or Cloudflare DNS, or the network's own DNS.
- **Hard to switch off:**
  - starts on boot and after updates, and restarts within seconds after a crash;
  - device admin blocks uninstalling;
  - optional Device Owner mode.
- **Parent PIN** with a lockout after 5 wrong tries. The icon can be hidden. To reopen the app, dial `*#*#5437#*#*`, tap the gear next to SafeShield Kids in VPN settings, or tap the notification.
- **Guided setup** with a self-test, including the extra steps Xiaomi, Redmi and POCO phones need.
- **Your own lists:** block or allow extra sites, or pause for 15 minutes or an hour. The blocklist updates itself every week.
- **Optional ad blocking** (off by default): about 105,000 ad and tracking domains (StevenBlack unified hosts + OISD small), which covers ads in many games and apps. YouTube ads can't be blocked by DNS, and rewarded ads in games stop giving rewards.
- **In-app updates:** the About & updates screen installs new versions from GitHub releases after checking the APK's SHA-256 against GitHub's published checksum. Android asks the parent to confirm.

## Install

Read **[INSTALL.md](INSTALL.md)**. Setup takes about 10 minutes on the child's phone. Two things matter most:

- Turn **Always-on VPN** on, but leave **Block connections without VPN** off. SafeShield Kids only filters DNS, so that setting would cut off the whole internet.
- On Xiaomi, Redmi and POCO phones, lock Settings with **App lock**. HyperOS lets anyone tap Force stop, even on a device admin app.

Android 8.0 or newer. The APK isn't on Google Play, so Android will show an "unknown app" warning.

## How it works

SafeShield Kids uses Android's `VpnService`, but it isn't a real VPN. The tunnel only covers DNS: a private DNS address, plus the well-known public DNS and DoH server addresses. All other traffic goes out normally, which keeps it fast and light on battery.

For each lookup, SafeShield Kids does one of the following:
- **Blocked name:** answers `0.0.0.0` / `::`.
- **Search engine:** answers with the SafeSearch address (for example `forcesafesearch.google.com`).
- **Anything else:** forwards the query to the chosen DNS (a family-safe one by default). If it can't be reached, it falls back to the network's own DNS.

The list is kept in a packed, sorted byte array, about 10 MB in memory with fast binary search.

**Limits:**
- It blocks whole sites by name, so adult content inside mixed sites (Reddit, X) isn't filtered.
- A child who knows Android well can turn the VPN off in Settings unless Family Link or Device Owner prevents it.
- If SafeShield Kids is stopped, the internet keeps working unfiltered.

## Building

```
./gradlew assembleDebug        # debug build (screenshots allowed)
./gradlew testDebugUnitTest    # unit tests
./gradlew assembleRelease      # needs keystore.properties (not in git)
```

Requires JDK 17+ (Android Studio's bundled JBR works). To rebuild the bundled blocklist, run `python tools/build_blocklist.py`.

## Releases

Each release is tagged `vX.Y.Z` and must attach:
- `SafeShield-Kids-vX.Y.Z.apk`
- `blocklist.txt` and `adblock.txt`, because the app's weekly update downloads them from the latest release.

The in-app updater finds the APK through GitHub's latest-release API (`SafeShield-Kids-*.apk`, or the old `KidShield-*.apk` name) and refuses it unless the asset has a SHA-256 digest that matches the download. Version 1.1.0 only knows the old name, so releases from 1.2.0 on also attach the same APK as `KidShield-vX.Y.Z.apk`.

Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## Licence

MIT, see [LICENSE](LICENSE). The bundled blocklist comes from StevenBlack/hosts (MIT) and OISD (GPL-3.0); see [NOTICE.txt](app/src/main/assets/NOTICE.txt).

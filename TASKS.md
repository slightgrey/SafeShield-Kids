# TASKS — SafeShield Kids (formerly KidShield)

Build in order. Each task ends with a test you can run on a real phone before moving on.

Test phone: POCO X7 Pro, HyperOS 4 / Android 17. Its mobile data is IPv6-only (464XLAT).

## Phase 1 — Project setup
- [x] 1.1 Create Kotlin Android project `com.vincelayte.kidshield` (minSdk 26, targetSdk 35), Gradle CLI build working from VS Code. **Test:** `./gradlew assembleDebug` installs and opens. *(AGP 9.5.3 built-in Kotlin, Gradle 9.9.3, compileSdk 37. Needs `JAVA_HOME` = Android Studio `jbr`. Installs and opens on the POCO.)*
- [x] 1.2 Create a release keystore + signing config (keystore kept out of git). **Test:** `assembleRelease` produces a signed APK. *(Keystore at `C:/Users/PC/.android/kidshield-release.jks`, secrets in git-ignored `keystore.properties`; `apksigner verify` passes, v2 scheme.)*
- [x] 1.3 Package structure: `vpn/`, `dns/`, `blocklist/`, `admin/`, `ui/`, `data/`, `receiver/`, `worker/`.
- [x] 1.4 Early POCO check: does the dialer fire `*#*#5437#*#*`, and does an active Device Admin grey out "Force stop" on MIUI/HyperOS? *(Secret code works. Force stop is **not** greyed out, and after a force stop protection stays off — Always-on doesn't restart it. Mitigation: App lock step in the wizard, `setUserControlDisabledPackages` in Device Owner mode.)*

## Phase 2 — Core VPN DNS filter
- [x] 2.1 `FilterVpnService`: tun `10.111.222.2/32`, DNS `10.111.222.1`, route only the DNS addresses. Foreground notification on a low-importance channel, type `systemExempted` (fallback `specialUse`). `setConfigureIntent()` and the notification tap open the PIN screen (FR-16). *(Key icon shows, browsing works. Service type confirmed on the phone: `types=0x400`.)*
- [x] 2.2 Read packets from tun, parse IPv4/IPv6 + UDP + DNS query name (own parser). *(Debug builds log every query with its verdict.)*
- [x] 2.3 Forward upstream with `protect()`ed sockets, EDNS0 1232, MTU 1500; TCP → RST, other UDP → ICMP unreachable; fallback chain incl. the network's own DNS. *(All sites load normally.)*
- [x] 2.4 IPv6 DNS (`fd00::1` route + public IPv6 resolvers). *(Works on the POCO's IPv6-only mobile data.)*
- [x] 2.5 Thread pool for upstream requests with timeout + fallback resolvers. *(Open question: 4 core threads queue requests before adding threads — see the review note to the user; not changed.)*

## Phase 3 — Blocklist
- [x] 3.1 `tools/build_blocklist.py` merges StevenBlack porn hosts (MIT) + OISD NSFW (GPL-3.0, noted in `assets/NOTICE.txt`) → 467,630 domains + `blocked.kidshield.test`.
- [x] 3.2 `DomainSet`: sorted packed byte array + offset `IntArray`, binary search, parent-domain match. Unit tested. *(Phone: whole app ≈ 16 MB Java heap + 13 MB native, under the 30 MB target.)*
- [x] 3.3 `0.0.0.0` / `::` for blocked names, empty NOERROR for other types (FR-5). *(Adult sites: Chrome shows "This site can't be reached"; normal sites load.)*
- [ ] 3.4 Custom block list + allow list (allow wins). *(Built + unit tested. Phone test pending: add/remove a domain in Settings and check it applies without a restart.)*

## Phase 4 — Bypass prevention
- [x] 4.1 SafeSearch for Google (187 domains), Bing, DuckDuckGo, YouTube (FR-2). *(All four resolve to their safe hosts on the phone.)*
- [x] 4.2 Public DNS IPs (8.8.8.8, 1.1.1.1, 9.9.9.9, OpenDNS, …, IPv4 + IPv6) routed into the tun and answered through the filter.
- [x] 4.3 DoH domains blocklisted; TCP to routed DoH/DoT IPs gets an RST; Firefox canary → NXDOMAIN. *(DoH hostnames resolve to 0.0.0.0 on the phone.)*

## Phase 5 — Persistence
- [x] 5.1 Manifest: `android.net.VpnService` intent filter + `SUPPORTS_ALWAYS_ON=true`. *(Always-on toggle available.)*
- [x] 5.2 `BootReceiver` on `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` (FR-24). *(Reboot and update-over-install both bring protection back.)*
- [x] 5.3 `onRevoke` handling + `START_STICKY` + JobScheduler watchdog (15 min). *(HyperOS doesn't restart a crashed sticky service; added a one-shot restart job scheduled from the crash handler. `am crash` test: protection is back in ~1.5 s (before: up to 15 min), and DNS answers wait for the blocklist to load. Force stop: see 1.4.)*
- [x] 5.4 Network change handling (Wi-Fi ↔ mobile data). *(Switching repeatedly on the POCO: filtering continues.)*

## Phase 6 — Admin & tamper resistance
- [x] 6.1 `AdminReceiver` + empty `<uses-policies/>`; `onDisableRequested` warning text. *(Admin active on the POCO.)*
- [ ] 6.2 Launcher activity-alias that can be disabled/enabled. *(Built. Phone test pending: icon disappears after "Finish and hide the icon", and all three reopen paths still work.)*
- [x] 6.3 SECRET_CODE receiver (`*#*#5437#*#*`) opens the PIN screen. *(Works on the POCO.)*
- [ ] 6.4 Device Owner mode: `setUninstallBlocked`, `setAlwaysOnVpnPackage(lockdown=false)`, `DISALLOW_CONFIG_VPN`, `DISALLOW_CONFIG_PRIVATE_DNS`, `setUserControlDisabledPackages`. *(Built. Test on a spare/reset phone via LADB, Android 11+; on MIUI remove Second Space/Dual apps first. Also test Family Link alongside Device Owner.)*

## Phase 7 — Parent UI
- [ ] 7.1 PIN create/verify; PBKDF2 hash in app-private SharedPreferences (FR-22); 5 wrong tries → 5-min lockout on `elapsedRealtime` + boot count (FR-21). *(Built; PIN works. Phone test pending: changing the system clock doesn't end the lockout.)*
- [x] 7.2 Setup wizard (FR-18), 8 steps incl. notification permission, VPN settings, battery + Xiaomi Autostart/App lock, Chrome/Private DNS guide. *(Completed on the POCO.)*
- [x] 7.3 Dashboard: status, blocklist size/date, blocked-today count, Private DNS + lockdown warnings (FR-25).
- [ ] 7.4 Settings: custom lists, upstream DNS, update URL, change PIN, timed pause (VPN stays up — FR-20), show/hide icon, Remove KidShield. *(Built. Phone test pending: pause 15 min → an adult site opens, Resume → blocked again.)*
- [ ] 7.5 Self-test (FR-23) with `blocked.kidshield.test`; icon hidden only if it passes. *(Built. Confirm the self-test passes on the POCO.)*

## Phase 8 — Updates
- [x] 8.1 JobScheduler weekly blocklist download (HTTPS only), validate (≥ 10k domains and ≥ half the current list), swap atomically, keep the old list on failure. *(Tested end to end against the v1.0.0 release.)*
- [x] 8.2 Publish `blocklist.txt` + the APK as GitHub release assets (slightgrey/KidShield) and list the app on android.vincelayte.me. The app downloads `releases/latest/download/blocklist.txt`, so every release must attach it. *(v1.0.0 released; app page https://android.vincelayte.me/app/kidshield/ in Security & privacy + Tools. Update tested on the POCO: "Updated: 467630 domains".)*

## Phase 9 — Release & QA
- [x] 9.1 R8/minify + shrink resources. *(Release APK 2.3 MB.)*
- [ ] 9.2 Test matrix: Chrome ✔, Firefox, Samsung Internet, an in-app browser (Facebook/Messenger), YouTube app — on Wi-Fi and mobile data.
- [ ] 9.3 24 h soak test on the POCO: reboot, idle overnight, battery check.
- [x] 9.4 `INSTALL.md` written; signed APK published as GitHub release v1.0.0.

## Phase 10 — v1.1.0: ad blocking, in-app updates, credits
- [x] 10.1 Ad list `adblock.txt` (StevenBlack unified + OISD small, ~105k domains) built by `tools/build_blocklist.py`; never blocks github.com / githubusercontent.com / vincelayte.me. `Verdict.BlockAd`, separate "ads blocked today" counter. Off by default; switch in Settings and at the end of setup. Weekly update downloads `adblock.txt` next to `blocklist.txt` while it's on.
- [x] 10.2 Phone test: ad blocking off → ad domains resolve normally; on → the POCO counted 26 blocked ad lookups within minutes, list 105,236 domains. *(Still to try: a game with banner ads.)*
- [x] 10.5 New look: green header with status pill, cards, stat tiles, pill buttons, setup progress bar; light/dark from the phone. Font weight via the 'wght' axis (HyperOS's MiSans ignores bold styles). Store screenshots retaken with `-Pscreenshots=true`.
- [x] 10.3 About & updates screen (PIN-protected): version, check/install from GitHub releases (SHA-256 must match the asset digest; package name + higher versionCode checked; PackageInstaller session, Android confirms), credits and licences. Weekly job + daily dashboard check; one notification per new version.
- [ ] 10.4 Phone test of the in-app install path: needs a release newer than the installed one (first real test: 1.1.0 → next version).

# PRD — SafeShield Kids (formerly KidShield)

Android app that blocks adult content on a child's phone using an on-device (local) VPN DNS filter. Installed by APK only — no PC, no USB, no server.

## 1. Goals

- Block adult websites across all browsers and apps on the phone.
- Install and set up entirely on the phone from a single APK.
- Hard for a child to notice, open, disable or uninstall.
- Parent can manage it with a PIN.
- No data leaves the phone except normal DNS queries to a family-safe upstream resolver and the optional blocklist download (FR-8).

## 2. Non-goals (v1)

- No remote dashboard, accounts or cloud server.
- No screen-time limits, app blocking or location tracking (use Google Family Link for those).
- No HTTPS content inspection (domain-level blocking only).
- No iOS version.

## 3. Users

- **Parent (admin):** installs, sets PIN, configures, updates.
- **Child (end user):** uses the phone normally; should see only a "site can't be reached" error on blocked sites.

## 4. Target devices

- Android 8.0+ (minSdk 26), targetSdk 35.
- Must be tested on Xiaomi/POCO (MIUI/HyperOS) — aggressive battery killing.

## 5. Tech stack

- Kotlin, single module, no Compose required (Views or Compose — either is fine; keep APK small).
- Built in VS Code + Claude Code, Gradle CLI, signed release APK.
- No third-party SDKs, no analytics.
- Distributed via android.vincelayte.me (APK hosted on GitHub releases) or direct file share.

## 6. Architecture

```
App traffic ──DNS query──► VPN tun (10.111.222.1 / fd00::1) ──► FilterVpnService
                                                     │
                              blocked? ──yes──► reply 0.0.0.0 / :: (other types: empty NOERROR)
                                       └─no──► forward to upstream (1.1.1.3, fallbacks) via protected socket ──► reply
```

- `FilterVpnService` (extends `VpnService`) creates a tun interface that routes **only**:
  - the fake DNS server addresses `10.111.222.1` and `fd00::1` (set as the VPN's DNS servers),
  - known public DNS IPs, IPv4 and IPv6 (8.8.8.8, 8.8.4.4, 1.1.1.1, 1.0.0.1, 9.9.9.9, 208.67.222.222, 2001:4860:4860::8888, 2606:4700:4700::1111, etc.) so apps with hard-coded DNS are also captured,
  - known DNS-over-HTTPS/DoT server IPs, whose non-DNS traffic is **rejected** so browsers fall back to system DNS.
- All other traffic goes out normally (no full tunnel → no speed or battery hit).
- Packet handling inside the tun, per protocol/port (never silently drop TCP — that makes clients wait for a timeout):
  - UDP/53 → parse the DNS query and filter it.
  - Any TCP (53, 443, 853, …) → reply with TCP RST so the client fails fast and falls back (covers DoH, DoT, and Android's "Automatic" Private DNS probe to `10.111.222.1:853`).
  - Other UDP (e.g. UDP/443 HTTP/3 DoH) → ICMP port unreachable (or drop).
- Upstream queries are sent with EDNS0 (UDP payload size ≥ 1232) so answers aren't truncated (no TCP/53 retry needed); the tun MTU must fit the largest answer.
- Domain matching: lowercase, strip trailing dot, IDNs compared in punycode; exact + parent-domain match.
- Allowed queries forwarded to upstream in this order: **Cloudflare for Families `1.1.1.3` → `1.0.0.3`** → CleanBrowsing Family → the underlying network's own DNS servers (from `LinkProperties`) as last resort, for networks that block outbound port 53. In the last case the blocklist still applies; only the second filtering layer is lost.
- Upstream sockets protected with `VpnService.protect()` to avoid loops.

## 7. Functional requirements

### 7.1 Filtering
- FR-1 Block domains in the bundled blocklist and all their subdomains.
- FR-2 Enforce SafeSearch: rewrite `google.*`, `bing.com`, `duckduckgo.com`, `youtube.com` to their safe-search/restricted hosts (`forcesafesearch.google.com`, `strict.bing.com`, `safe.duckduckgo.com`, `restrictmoderate.youtube.com`).
  - Bundle the full list of Google country domains (~190, `www.google.*` and `google.*`).
  - YouTube hosts: `www.youtube.com`, `m.youtube.com`, `youtubei.googleapis.com`, `youtube.googleapis.com`, `www.youtube-nocookie.com`.
  - Answer with the safe host's resolved A/AAAA records (or CNAME + A/AAAA), not a bare CNAME.
- FR-3 Block known DoH/DoT endpoints (domains + IPs) so browsers can't bypass.
- FR-4 Parent-managed custom block list and allow list (allow list wins).
- FR-5 Blocked domains return `0.0.0.0` (A) / `::` (AAAA); all other query types for a blocked name (HTTPS/SVCB, MX, …) return an empty NOERROR answer. Never NXDOMAIN (some apps then retry other resolvers).

### 7.2 Blocklist
- FR-6 Ship a bundled blocklist in `assets/` (built from StevenBlack "porn" hosts variant + OISD NSFW, deduplicated). Check OISD's licence terms before bundling (StevenBlack is MIT). Include a test-only domain (`blocked.kidshield.test`) for the self-test.
- FR-7 Load into a memory-efficient structure: a sorted, packed byte array of reversed domains + an offset `IntArray`, searched with binary search (alternative: sorted `LongArray` of 64-bit domain hashes). Target < 30 MB RAM. (A `HashSet<String>` of several hundred thousand domains costs ~40–60 MB — don't use it.)
- FR-8 Optional weekly background update via JobScheduler (no WorkManager dependency) from an **HTTPS** URL the parent sets (default: `blocklist.txt` of the latest GitHub release, `https://github.com/slightgrey/KidShield/releases/latest/download/blocklist.txt`, so every release must attach it). Validate size and line format before swapping; keep the current list if the download fails or validation fails (an empty or tiny list must never replace a good one).

### 7.3 Always-on / persistence
- FR-9 Support Android Always-on VPN (`SUPPORTS_ALWAYS_ON` metadata = true).
- FR-10 `BOOT_COMPLETED` receiver restarts the VPN after reboot.
- FR-11 Foreground service with a minimal-importance notification channel ("Protection active"). Declare the correct `foregroundServiceType` for targetSdk 34+ (check current docs; Android 15 limits which FGS types may start from `BOOT_COMPLETED`). Tapping the notification opens the PIN screen.
- FR-12 Auto-restart if the service is killed by the system (`START_STICKY` + JobScheduler watchdog every 15 min). HyperOS doesn't restart a crashed sticky service, so the crash handler also schedules a one-shot watchdog run ~1 s later; until the blocklist is loaded, DNS answers wait (max 5 s) instead of passing unfiltered. Note: a user force-stop cancels scheduled jobs, so the watchdog can't recover from it; force-stop is prevented instead by Device Admin (FR-13). `onRevoke` (another VPN app took over or the user revoked consent) can't be fixed silently — `prepare()` then needs user consent again; Always-on VPN prevents takeover, and the dashboard shows the stopped state.
- FR-24 `MY_PACKAGE_REPLACED` receiver restarts the VPN after an app update.

### 7.4 Tamper resistance
- FR-13 Device Admin receiver; while active, the app can't be uninstalled without deactivating admin first, and AOSP disables "Force stop" in App info. **HyperOS 4 (POCO, Android 17) does not**: Force stop stays enabled, and a force stop leaves the app in the stopped state (no broadcasts, jobs cancelled, Always-on doesn't restart it), so protection stays off until the app is reopened. Mitigations: HyperOS App lock on Settings + Security (wizard step 4, Xiaomi only), or Device Owner `setUserControlDisabledPackages` (FR-17). `device_admin.xml` declares no deprecated policies (targetSdk 29+ throws `SecurityException` for them) — empty `<uses-policies/>` or `force-lock` only.
- FR-14 `onDisableRequested` returns a warning text shown in the system's deactivate dialog ("This turns off protection — ask a parent"). It can't require a PIN; the child can still confirm (see §9).
- FR-15 After setup, the launcher icon is hidden (disable launcher activity-alias). Note: on Android 10+ a stand-in icon may still appear unless the app is Device Owner; it opens App info, not the app.
- FR-16 Ways to reopen the app once the icon is hidden (the App info "Open" button disappears with the launcher activity, so it is **not** a fallback):
  1. Dial secret code `*#*#5437#*#*` (SECRET_CODE receiver) — **verify on POCO**.
  2. Settings → VPN → gear next to KidShield (`VpnService.Builder.setConfigureIntent()`).
  3. Tap the "Protection active" notification (FR-11).
  All three open the PIN screen.
- FR-17 Optional Device Owner mode: if the app is set as Device Owner (via on-device wireless ADB, Android 11+), apply `setUninstallBlocked`, `setAlwaysOnVpnPackage(lockdown=false)`, `addUserRestriction(DISALLOW_CONFIG_VPN, DISALLOW_CONFIG_PRIVATE_DNS)` and `setUserControlDisabledPackages` (API 30+: disables Force stop and Clear data). `DISALLOW_CONFIG_VPN` stops the child turning Always-on off.
- **Lockdown ("Block connections without VPN") must stay OFF.** KidShield routes only DNS through the VPN; lockdown rejects all traffic that doesn't go through the VPN, so it cuts off the whole internet (confirmed on the POCO, Android 17). Fail-closed protection would need a full tunnel with a user-space TCP/IP stack, which is out of scope (§2, §8).

### 7.5 Parent UI (PIN-protected)
- FR-18 First-run setup wizard:
  1. Create 4–6 digit PIN
  2. Grant VPN permission
  3. Allow notifications (Android 13+ `POST_NOTIFICATIONS`; needed for the FR-16 notification entry point)
  4. Activate Device Admin
  5. Open VPN settings → guide to enable Always-on (and leave "Block connections without VPN" OFF — see FR-17)
  6. Battery optimization exemption (+ MIUI Autostart deep link + MIUI per-app battery saver "No restrictions")
  7. Guide to turn off Chrome Secure DNS and set Private DNS to Off
  8. Run self-test → hide icon (icon stays visible if the self-test fails)
- FR-19 Dashboard: status (on/off), blocklist size + last updated, blocked-today count.
- FR-20 Settings: custom block/allow lists, upstream DNS choice, update URL, change PIN, pause protection (timed: 15 min / 1 hr), show/hide icon. Pause keeps the VPN running and only skips the blocklist and SafeSearch checks, so Always-on stays satisfied and the dashboard state stays simple.
- FR-21 Wrong PIN 5× → 5-minute lockout. Store the lockout end using `elapsedRealtime` + boot count so changing the system clock doesn't skip it.
- FR-22 PIN stored as salted hash (PBKDF2) in app-private SharedPreferences. (`androidx.security` EncryptedSharedPreferences is believed deprecated — verify; the hash doesn't need extra encryption.)
- FR-25 Dashboard warns when Private DNS is set to a hostname (`LinkProperties.getPrivateDnsServerName()`, API 28+): strict Private DNS either bypasses the filter or breaks DNS.

### 7.6 Self-test
- FR-23 Built-in test resolves the test-only blocked domain (`blocked.kidshield.test`) and a known allowed domain and reports pass/fail.

## 8. Non-functional requirements

- APK < 15 MB.
- DNS lookup overhead < 20 ms on average.
- Battery: no measurable drain beyond normal (DNS-only routing).
- No logs of browsing history stored beyond a daily blocked count (debug builds may log queries; release builds must not).
- Works on Wi-Fi and mobile data, survives network switches.
- Works on IPv4-only, dual-stack and IPv6-only (464XLAT) networks.

## 9. Known limitations

- Child can still deactivate Device Admin / turn off VPN in Android Settings unless Family Link restricts Settings, or the app is Device Owner. The FR-14 warning is text only.
- Apps that use their own encrypted DNS on unknown IPs, or VPN/proxy apps, can bypass — block installing apps via Family Link.
- If another VPN app is allowed to take over (no Always-on), protection stops and can only be restored with the parent's consent.
- Fail-open: because lockdown can't be used (FR-17), if the VPN stops (crash, killed, switched off in Settings) the phone keeps working without filtering until Always-on / the watchdog restarts it. The dashboard and the missing key icon show this.
- Status-bar key icon is always visible while the VPN is on (Android rule).
- Domain-level only: adult content on mixed sites (e.g. Reddit, X) is not filtered unless the whole domain is blocked.
- Device Owner and Family Link may not work together (Family Link may refuse to supervise a device with a Device Owner app) — **test before recommending both**.
- Play Protect may flag a sideloaded app that hides its icon and uses Device Admin + VPN as stalkerware-like. Mitigate: clear app name and description, keep the visible notification, register as a verified Android developer (Google's sideloading developer-verification requirement is rolling out by region in 2026–27), and appeal to Play Protect if flagged.

## 10. Install flow (parent, on the phone)

1. Allow "Install unknown apps" for the browser → download APK from android.vincelayte.me → install.
2. Open app → setup wizard (FR-18).
3. Self-test passes → icon hides.
4. Recommended: set up Google Family Link to lock Settings, app installs and uninstalls.
5. Optional maximum lock: Device Owner via Wireless debugging + LADB/Shizuku (`dpm set-device-owner com.vincelayte.kidshield/.admin.AdminReceiver`; requires removing accounts temporarily).
   - Wireless debugging needs Android 11+; on Android 8–10 this step needs a PC.
   - MIUI/HyperOS: remove Second Space and Dual apps first (extra users make `set-device-owner` fail), and enable "USB debugging (Security settings)", which needs a Mi account.

## 11. Success criteria

- Known adult sites fail to load in Chrome, Firefox, Samsung Internet and in-app browsers.
- Google/Bing/YouTube are forced into safe mode.
- Protection survives reboot, app update, network change and 24 h of idle on a POCO phone.
- Child cannot open the app without one of the FR-16 entry points + PIN. Without Device Owner, on Android 10+ the child may reach App info but cannot uninstall the app while Device Admin is active. Force stop is blocked on AOSP by Device Admin; on HyperOS only by App lock or Device Owner (FR-13).

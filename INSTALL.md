# Installing SafeShield Kids

SafeShield Kids blocks adult websites on your child's Android phone and turns on SafeSearch for Google, Bing, DuckDuckGo and YouTube. It works on the phone itself: no account, no subscription, and no browsing history is stored.

Setup takes about 10 minutes. Do it on the child's phone, with the child away.

**You need:** the child's phone (Android 8 or newer), Wi-Fi or mobile data, and a 4–6 digit PIN that your child doesn't know.

---

## 1. Install the app

1. On the child's phone, open Chrome and go to **https://android.vincelayte.me/app/safeshield-kids/** and tap **Download**. (The APK is also on [GitHub releases](https://github.com/slightgrey/SafeShield-Kids/releases/latest).)
2. When the download finishes, tap **Open**.
3. If Android says the browser isn't allowed to install apps, tap **Settings**, turn on **Allow from this source**, and go back.
4. Tap **Install**.
   - If Play Protect warns about an unknown app, tap **More details → Install anyway**. SafeShield Kids isn't in the Play Store, so Android shows this warning.
5. After installing, turn **Allow from this source** off again (Settings → Apps → Chrome → Install unknown apps). This stops your child installing other apps the same way.

## 2. Run the setup wizard

Open **SafeShield Kids**. The wizard has 8 steps. Follow each one; the parts below are the ones that need care.

| Step | What to do |
|---|---|
| 1. Create a parent PIN | 4–6 digits. Write it down somewhere safe. 5 wrong tries lock the PIN screen for 5 minutes. |
| 2. Allow the filter | Tap **OK** on Android's VPN request. SafeShield Kids is not a real VPN: only website-name lookups go through it, and it stays on the phone. |
| 3. Allow notifications | Tap **Allow**. The silent "Protection active" notification is one of the ways to reopen SafeShield Kids later. |
| 4. Protect against uninstall | Tap **Activate** on the device admin screen. **Xiaomi, Redmi, POCO:** also do the App lock part of this step (see below). |
| 5. Turn on Always-on VPN | In VPN settings, tap the gear next to SafeShield Kids. Turn **Always-on VPN ON** and leave **Block connections without VPN OFF**. |
| 6. Keep SafeShield Kids running | Tap **Allow background usage**: on the page that opens, **Allow background usage** must be ON (after step 4 Android keeps it on and greys it out). **Xiaomi:** turn **Autostart** on, and in App info turn **Pause app activity if unused** off. |
| 7. Close browser loopholes | Chrome → ⋮ → Settings → Privacy and security → **Use secure DNS → OFF**. Phone settings → **Private DNS → Off**. |
| 8. Test and finish | Tap **Run self-test**. When everything passes, tap **Finish and hide the icon**. |

> **Important — leave "Block connections without VPN" OFF.** It sounds safer, but with SafeShield Kids it cuts off the whole internet.

### Xiaomi, Redmi and POCO phones (HyperOS / MIUI)

On these phones a child can still tap **Force stop** on SafeShield Kids' App info page, and that switches protection off until you reopen the app. To prevent it:

1. Open the **Security** app → **App lock**.
2. Set an App lock password or pattern that your child doesn't know.
3. Lock **Settings** and **Security**.

The wizard's **Open Security app** button (step 4) takes you there.

## 3. After setup

- The SafeShield Kids icon disappears from the home screen. A small **key icon** stays in the status bar: Android always shows it while a VPN is on. If the key icon is gone, protection is off.
- To check that it works, open Chrome and try a known adult site: you should see *"This site can't be reached"*. A Google image search should show filtered results.

### How to reopen SafeShield Kids

With the icon hidden, use any of these, then enter your PIN:

1. **Dial `*#*#5437#*#*`** in the phone app (you don't need to press call).
2. **Settings → VPN** (or Connection & sharing → VPN) → tap the **gear** next to SafeShield Kids.
3. Pull down the notifications and tap **"Protection active"**.

### What you can do in the app

- **Dashboard:** whether protection is on, the blocklist size and date, and how many lookups were blocked today. It also warns you if Private DNS or "Block connections without VPN" is set wrongly.
- **Pause protection** for 15 minutes or 1 hour (for example, to look something up yourself). It resumes by itself.
- **Block or allow** extra websites. An allowed site always wins over the blocklist.
- **Update the blocklist.** It also updates itself once a week.
- **Block ads** in games and apps (Settings → Block ads in apps and games; off by default). It can't block YouTube ads, and "watch an ad for a reward" buttons in games stop working.
- **About & updates:** check for a new version of SafeShield Kids and install it. The first time, Android asks you to allow "Install unknown apps" for SafeShield Kids. SafeShield Kids also shows a notification when a new version is out.
- **YouTube Restricted Mode** (on by default) hides unsuitable videos and all comments. Turn it off in Settings if you want comments. Google, Bing and DuckDuckGo keep SafeSearch.
- **DNS:** the default, Cloudflare for Families, is best for most families because it also blocks adult sites. You can choose normal Google or Cloudflare DNS, or turn it off to use the network's own DNS. The blocklist still works with all of them.
- **Change PIN**, and **show or hide the icon**.

## 4. Recommended: Google Family Link

SafeShield Kids can't stop a determined child from switching things off in Android Settings. **Google Family Link** (free) closes most of these gaps: it can block new app installs and uninstalls and limit access to Settings. Set it up from the parent's own phone using the Family Link app.

## 5. Optional: maximum lock (Device Owner)

For older children who know their way around Settings, SafeShield Kids can be made the phone's **Device Owner**. It then:
- can't be uninstalled or force-stopped (on any brand, including Xiaomi)
- keeps the VPN settings locked
- keeps Private DNS locked

This is for technical parents, and it has limits:
- Android 11 or newer to do it on the phone (older phones need a computer with ADB).
- All accounts (Google, Mi, etc.) must be removed from the phone first and added back afterwards.
- On Xiaomi: delete **Second Space** and **Dual apps** first. Turn on **USB debugging (Security settings)** in Developer options; this needs a Mi account to be signed in.
- It may not work together with Family Link. Pick one.

Steps:
1. Settings → About phone → tap **Build number** (or **OS version** on Xiaomi) 7 times to turn on Developer options.
2. Developer options → turn on **Wireless debugging**.
3. Install a local ADB app (for example **LADB** or **Shizuku**) and pair it with Wireless debugging.
4. Run:
   ```
   dpm set-device-owner com.vincelayte.kidshield/.admin.AdminReceiver
   ```
   (The app was called KidShield before version 1.2.0. Its package name didn't change, so the command still says `kidshield`.)
5. Add the accounts back. Open SafeShield Kids: the dashboard shows **Device Owner (maximum lock)**.

To undo it, use **Remove SafeShield Kids** in the app (it releases Device Owner for you).

## 6. Removing SafeShield Kids

Open SafeShield Kids (see "How to reopen") → **Settings → Remove SafeShield Kids…** → enter your PIN and confirm. It turns off filtering and device admin, shows the icon again, and opens the uninstall screen.

## What SafeShield Kids can't do

- It blocks whole websites by name. Adult content inside mixed sites such as Reddit or X isn't filtered unless the whole site is blocked.
- Without Family Link or Device Owner, a child who knows Android well can turn off the VPN or device admin in Settings. SafeShield Kids then stops filtering, and the key icon disappears.
- If SafeShield Kids is stopped, the internet keeps working without filtering. It restarts itself within a few seconds after a crash and within 15 minutes if Android stops it, but not after a **Force stop**. That's why App lock (Xiaomi) or Device Owner matter.
- VPN or proxy apps, and apps with their own encrypted DNS, can get around it. Block new app installs with Family Link.

## If something goes wrong

| Problem | Fix |
|---|---|
| No internet after setup | Settings → VPN → SafeShield Kids gear → turn **Block connections without VPN OFF**. |
| Adult sites still open | Check the key icon is showing. Turn Chrome's **Use secure DNS** off and **Private DNS** off. Then open SafeShield Kids → Run self-test. |
| YouTube comments are missing | Settings → **YouTube Restricted Mode** → turn it off, then close YouTube completely and open it again. If DNS is set to CleanBrowsing or AdGuard Family, choose another one: they restrict YouTube by themselves. Comments also stay hidden on videos made for kids and on some supervised Google accounts. |
| Key icon missing | Reopen SafeShield Kids and tap **Start protection** on the dashboard. Check Always-on VPN is still on. |
| Forgot the PIN | There is no reset. Uninstall: deactivate SafeShield Kids under Settings → Security → Device admin apps, then uninstall it, then reinstall and set it up again. |

# Setting up Activity+ for Android

[Deutsch](SETUP.de.md)

You can check battery level, temperature and storage immediately. Usage access, notifications and
pro mode are optional. History and personal forecasts need time to build up.

## 1. Install

1. Download the APK from [activityplus.xyz](https://activityplus.xyz/#android) or the
   [releases](https://github.com/robbyczgw-cla/activity-plus-android/releases) and open it.
2. Android asks to allow installs from your browser or file manager. Allow it, install, then turn that
   permission off again.
3. Or let [Obtainium](https://github.com/ImranR98/Obtainium) install and update it: [add Activity+ to Obtainium](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/robbyczgw-cla/activity-plus-android), or add `https://github.com/robbyczgw-cla/activity-plus-android` by hand.

Updates install over the old version as long as they come from the same place: all releases are signed
with the same key (certificate SHA-256 `07:38:FA:A1:25:50:6A:DD:65:72:8D:08:7D:DB:AE:79:CB:A8:C2:AD:87:B3:96:C0:CC:8D:15:03:32:51:C3:C1`).

## 2. First start

Tap **Start** to go straight to the overview. The welcome screen also lets you choose how Activity+ works.

- Tap **Language** to change the app language on Android 13 or later. It follows the phone's language by default.
- **Record in the background** is on by default. Activity+ stores up to 30 days of readings on this phone.
  Turn it off to measure only while the app is open. This pauses minute-by-minute history and alerts.
  Opening a screen may still save a comparison value such as daily storage usage. You can change the setting
  later in **Settings → Live status**.
- To compare apps, tap **Open usage access** and enable Activity+ in Android. This lets Activity+
  see which app is on screen and how much data and storage each app uses.
- With background recording on, tap **Allow notifications** on Android 13 or later for live values in
  the status bar and alerts. If you already declined, tap **Open notification settings** to change your choice.

### Try these first

| What you want to know | Where to look |
|---|---|
| Where is the cable test? | Tap the magnifying glass in **Overview**, type *cable* and tap the result. Try *heat* or *export* the same way. |
| Will the battery last until 8 pm? | Unplug the phone. Open **Battery planner** from the magnifying glass, tap the time and pick 8 pm. Choose a reserve such as 15%. The planner shows how much you can use per hour and estimates the charge left once it has enough data. |
| Which app used all that data? | With usage access, tap **Data today** in **Overview**. In **Apps**, choose **Background data** to narrow it down. Search by app or package name. Tap the star in an app's details to save it, then use the star beside search to show only favorites. |
| What happened this morning? | After a few minutes of recording, open **History** and drag the handles under the chart to select a period. Check battery level, peak temperature and screen time. The levels include any charging. The time estimates skip gaps in recording. Tap **Show all** to reset. |

## 3. Keep it measuring in the background

Several phone makers stop apps in the background on their own. Then the status bar value disappears, the
history gets gaps and widgets stop updating. Allow Activity+ once (menu names differ by version):

| Maker | Setting |
|---|---|
| vivo (OriginOS, Funtouch) | Battery → background power consumption → Activity+ → allow; turn on autostart; lock it in recent apps |
| Xiaomi (HyperOS, MIUI) | App info → Battery saver → No restrictions; Autostart on |
| Samsung (One UI) | App info → Battery → Unrestricted; remove it from "Sleeping apps" |
| OnePlus / Oppo / Realme | App info → Battery usage → allow background activity and auto launch |
| Pixel and others | App info → Battery → Unrestricted |

If the value does not show in the status bar, check that the phone shows notification icons there (some
makers show only a count by default).

## 4. Pro mode (optional)

Android does not let apps see other apps' background battery use, memory or CPU. The pro mode reads
Android's own reports once, when you tap *Measure now* (Apps or Battery → *Measure precisely*). It runs only
Android's read-only reports (`dumpsys batterystats`, `meminfo`, `cpuinfo`, `appops`, `alarm`, `jobscheduler`,
`thermalservice`, `deviceidle`) and, when requested, grants only its own fixed read permissions; it refuses everything else.
Activity+ has no internet permission, so nothing it reads can leave the phone.

For setup without a computer, use the guided Shizuku route below. A computer is an alternative. You can also use Shizuku temporarily for memory and CPU.

| | Computer grant | Shizuku |
|---|---|---|
| Battery per app since the last charge, background included | yes | yes |
| Memory and CPU per app | no (Android keeps those reports closed to apps) | yes |
| Developer options afterwards | off | off after permanent setup; on for memory and CPU measurements |
| After a phone restart | grant stays | permanent grant stays; restart Shizuku for memory and CPU |

### Computer grant (battery per app, permanent)

1. Settings → About phone → tap the build number (vivo: software version) seven times to turn on
   developer options. Turn on **USB debugging**.
2. Connect the phone to a computer with [adb](https://developer.android.com/tools/releases/platform-tools)
   and accept the prompt on the phone.
3. Run (Activity+ shows this line with a copy button):
   ```
   adb shell "pm grant xyz.activityplus.android android.permission.DUMP && pm grant xyz.activityplus.android android.permission.PACKAGE_USAGE_STATS && pm grant xyz.activityplus.android android.permission.INTERACT_ACROSS_USERS && pm grant xyz.activityplus.android android.permission.BATTERY_STATS"
   ```
   Since 0.4.0, BATTERY_STATS adds wakeups and wakelocks per app and the battery's own data. Already granted
   before? Just run the line again. Some Android 16 phones also know `ACCESS_FINE_POWER_MONITORS` (exact power
   per component); Activity+ then adds it to the line it shows. Other phones reject it as "Unknown permission".
4. **Wait about ten seconds**: Android saves the grant a moment later, and a restart within that time loses it.
5. Turn USB debugging and developer options off again.
6. In Activity+, *Measure precisely* now says **Ready (computer grant, battery only)**.

With this grant Activity+ also reads the battery report on its own: when you plug in, each morning and every three hours on battery. That gives the "Last night" card, "Total battery use today" and 30 days of battery per app. Turn it off in Settings → *Automatic battery measurement*.

No cable? *Wireless debugging* (Android 11+) works the same way: pair once with `adb pair <ip>:<port> <code>`,
then `adb connect <ip>:<port>` and run the line above.
- Tap the words *Wireless debugging*, not just the switch, then *Pair device with pairing code*.
- The pairing dialog has its own port, which changes every time; the IP and port on the page behind it are
  for `adb connect`.
- Keep the pairing dialog open until `adb pair` reports success: Android closes it, and the code becomes
  invalid, as soon as you leave Settings. If you need the phone to pass the code on, use split screen
  (recent apps → app icon → *Split screen*) or read it off from a second device.

Some makers block `pm grant` until an extra switch is on, during setup only:
Xiaomi: *USB debugging (Security settings)*; OnePlus/Oppo: *Disable permission monitoring* (newer: *Disable system optimization*).

### Shizuku: permanent access without a computer (recommended)

1. Open *Measure precisely* → *Set up permanent pro access* (also in Settings). Install Shizuku.
2. Enable developer options, turn on Wireless debugging (Android 11 or newer), and follow Shizuku's pairing and start instructions. Return to Activity+.
3. Allow Activity+ in Shizuku, then tap *Grant permanently*. Check that every supported permission says granted. If a grant fails, follow the maker-specific advice in the app or use the computer route above.
4. Wait about ten seconds before restarting so Android can save the grants. You can then switch off Shizuku and developer options; the grants survive restarts. They unlock background battery per app, wakeups, battery data and other supported system reports. Repeat after reinstalling Activity+.

Memory and CPU per app still require Shizuku running when you measure. On Android 10 use the computer route.

## 5. Storage and media

The Storage page works with usage access alone. *Check media* asks for access to photos, videos and audio
the first time you use it (Android 14 also offers "limited access" to selected photos). Activity+ only reads
the file list and sizes, and deletes nothing itself: deleting goes through Android's own confirmation.
You can take the access back any time in app info → Permissions.

## 6. Banking apps and security

- Banking and ID apps often refuse to run while developer options are on. After permanent setup by either route, turn developer options off and keep the pro battery figures. Turn them on again only for Shizuku memory and CPU measurements.
- Activity+ uses no accessibility service, no overlay and no root, the usual triggers of those checks.
- After pairing a computer for wireless debugging, remove it under *Wireless debugging → Paired devices* and
  tap *Revoke USB debugging authorizations* in developer options.
- The grant lets Activity+ read system reports, which in principle include more than battery figures.
  Activity+ runs only the read-only reports listed in section 4, has no internet permission, and the source is
  in this repository.
  Uninstalling Activity+ removes the grant.

## 7. When the grant is gone

It survives restarts and turning developer options off. It is removed when Activity+ is uninstalled or
reinstalled, on a factory reset, and on Android 11–14 sometimes when Activity+ updates. *Measure precisely*
then says *Not set up*; repeat section 4. Everything else keeps working without it.

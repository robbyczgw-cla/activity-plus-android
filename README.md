<p align="center"><img src="docs/media/banner.png" alt="Activity+ for Android. Which apps were active when your battery dropped?" width="900"></p>

<p align="center">
  <a href="https://activityplus.xyz/#android"><b>Download</b></a> &nbsp;·&nbsp;
  <a href="docs/SETUP.md"><b>Setup guide</b></a> (<a href="docs/SETUP.de.md">Deutsch</a>) &nbsp;·&nbsp;
  <a href="https://github.com/robbyczgw-cla/activity-plus-android/releases">Releases</a> &nbsp;·&nbsp;
  <a href="https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/robbyczgw-cla/activity-plus-android">Add to Obtainium</a> &nbsp;·&nbsp;
  <a href="https://github.com/robbyczgw-cla/activity-plus">Mac version</a>
</p>

<p align="center">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-26A862">
  <img alt="No root" src="https://img.shields.io/badge/root-not%20needed-3E6BFF">
  <img alt="No internet permission" src="https://img.shields.io/badge/internet%20permission-none-15172B">
  <img alt="MIT" src="https://img.shields.io/badge/license-MIT-8B5CF6">
</p>

# Activity+ for Android

**Find out what was running when your phone got hot, your battery dropped or your data usage spiked.**

Activity+ connects the readings on your phone with app activity and takes you to the relevant Android
settings. It never closes apps or deletes anything on its own. Measurements stay on your phone and
the app has no internet permission. The Android sibling of [Activity+ for Mac](https://github.com/robbyczgw-cla/activity-plus)
is built with Kotlin and Jetpack Compose for Android 10 or later, in eight languages.

<p align="center">
  <img src="docs/media/overview.png" alt="Overview with a verdict and live cards" width="200">&nbsp;
  <img src="docs/media/apps.png" alt="Searchable app list ranked by energy used while each app was visible" width="200">&nbsp;
  <img src="docs/media/battery.png" alt="Battery in watts, current and voltage" width="200">&nbsp;
  <img src="docs/media/history.png" alt="Selected time range and summary in History" width="200">
</p>

## Download

- **APK** from [activityplus.xyz](https://activityplus.xyz/#android) or the [GitHub releases](https://github.com/robbyczgw-cla/activity-plus-android/releases),
  each with its SHA-256.
- **Updates** with [Obtainium](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/robbyczgw-cla/activity-plus-android),
  straight from the GitHub releases.
- Signing certificate SHA-256: `07:38:FA:A1:25:50:6A:DD:65:72:8D:08:7D:DB:AE:79:CB:A8:C2:AD:87:B3:96:C0:CC:8D:15:03:32:51:C3:C1`

You can start without granting any permissions. Enable usage access to compare apps and
notifications to see live values and alerts. Choose whether Activity+ should keep measuring while
closed. The [setup guide](docs/SETUP.md) covers these options and phone-specific settings.

## Try it in 1.0

| Question | Where to start |
|---|---|
| Will my battery last until 10 pm? | Unplug, tap the magnifier on Overview and search for **Battery planner**. Pick a time and the charge you want in reserve. |
| What happened this morning? | Under **History**, drag the handles below the chart. The summary shows recorded battery levels, screen time, peak temperature and gaps. |
| Which app used my data? | Tap **Data today** and switch to **Mobile data** or **Background data**. Search by app or package name. Star an app in its details to follow it. |
| Why is my phone hot? | Search for **heat** to open the thermal history. Try **cable**, **night** or **export** to jump to other tools. |

## What it does

### Which apps were active?
- **Overview** shows a system check, today's screen time and data usage, and live readings. Search for a symptom to open the matching tool.
- **Night check** compares deep sleep, Doze and battery drain with your usual nights. Look for wakeups, Android services and weak signal.
- **Since the update**: what changed for an app after it was updated.
- **Apps** lets you search, star favorites and rank by screen time, traffic, storage, service time or **interrupting notifications**.
  The on-screen energy ranking measures what the whole phone used while each app was visible. Background work can contribute to that total.
  Share an **App report card (A–F)** as an image or text.
- **Inside System & Play Services**: what really kept the phone awake behind "Android System" and "Google Play Services", in plain words (computer grant).
- **System update**: battery, sleep and heat before and after an Android update or security patch.
- **New apps check-in**: what a new app does in the background after its first three days.
- **Who interrupts you**: notifications that made a sound, vibrated or popped up per app, and how often the screen came on right after (from Android's usage events, no notification access).
- **Crashes and exemptions**: apps that crashed or froze recently, and apps allowed to skip battery saving.
- **Why slow?** Plain-language findings, each with a button into the Android screen that fixes it, plus **"I did this"** before-and-after tracking.
- **Weekly report** every Monday: the apps with the most battery, screen time and data against the week before.

### Battery, precisely
- The **battery planner** estimates the charge left at your chosen time and shows the hourly budget to keep a reserve.
- Power in watts, averaged and live, current next to voltage, percent per hour, time to full or empty.
- Sessions from plug to unplug, a 30-second **charger and cable test**, the measured capacity as a trend.
- **Charge alarms** at a limit such as 80 %, when full and when the battery gets warm while charging.
- **Charging as a Live Update** on Android 16: level, power and "full at" in the status bar.
- **Remaining time by your pattern**, **charging habits** with advice and an ageing forecast, cost per hour of use per app.
- **Heat and throttling**: when Android slowed the phone down, and which app was on screen.

### Storage
- Breakdown, **growth per app** and "storage full in about N days".
- Caches, unused apps, large and old media, duplicates. Deleting only through Android's own dialog.
- A storage speed test.

<p align="center">
  <img src="docs/media/storage.png" alt="Storage: breakdown, growth, caches" width="200">&nbsp;
  <img src="docs/media/hardware.png" alt="Hardware: chip, clocks per core, memory" width="200">&nbsp;
  <img src="docs/media/diagnosis.png" alt="Why is my phone slow?" width="200">
</p>

### Always in view
- A live value as the **status bar icon**, up to eight values in the notification, a Quick Settings tile.
- **Widgets**: one value, a panel with six values, a battery ring, the night check, a 6-hour history graph.
- **Share** a report as text or image, **export** your data as CSV and JSON and **import** it on a new phone.
- **Landscape, tablets and foldables**: navigation on the side and two columns. **Accessible**: TalkBack reads
  charts and values, large text does not clip.
- **Alerts** that name the cause: heat, full storage, a charger too weak for the load, an app drawing a lot of power.
- **History** keeps up to 30 days on the phone, one point per minute. Drag the handles to inspect a time range, including gaps in recording. Tap an event marker for updates, heat, crashes or your own changes.
- **Hardware**: chip with live clock per core, GPU, memory split, display modes, cameras, sensors.
- **Self-test**: on-demand check of every data source your phone provides.

### Pro diagnosis (optional)
Android keeps some things from normal apps. With a one-time grant from a computer, or with
[Shizuku](https://shizuku.rikka.app/), Activity+ can also show:

| | Computer grant | Shizuku |
|---|---|---|
| Background battery per app, every day, and a "Last night" card | yes | yes |
| **Who woke the phone**: wakeups, wakelocks, CPU and jobs per app | yes | yes |
| **Battery passport**: state of health, manufacturing date, charging policy | yes | yes |
| **Planned for tonight**: alarms and jobs per app, exact alarms that ignore Doze | yes | yes |
| **Sensor log**: who used location, camera, microphone, and in the background | yes | yes (permanent setup) |
| **Crashes & battery-saving exemptions** | yes | yes (permanent setup) |
| Memory and CPU per app | no | yes |
| Developer options afterwards | off, permanently | off after permanent setup (only needed while measuring RAM/CPU) |

Banking and ID apps keep working: the grant stays after you turn developer options off again. Power per
component (display, CPU, GPU, radio) comes from Android's own power meters on Android 15 and newer, without
any grant, on phones that have them. How to set it all up: [setup guide](docs/SETUP.md#4-pro-mode-optional).

### Private by design
No internet permission, no account, no analytics, no ads. Everything stays in the app's own data on the phone.
Settings → *Activity+ itself* shows what the app costs: its own CPU time, wakeups and what runs in the background.

## Build and test

Needs JDK 17+ and the Android SDK (platform 36). Put `sdk.dir=/path/to/sdk` in `local.properties`. The unit tests
also need a JDK 21 installed (Gradle finds it): Robolectric renders the cards as Android 16, which runs only on 21.

```bash
./gradlew :app:testDebugUnitTest      # unit tests: formatting, fuel gauge quirks, drain split, diagnosis, dumpsys parsers, cards with missing data
./gradlew :app:assembleRelease        # unsigned unless the release signing properties below are set
python3 -I scripts/l10n-check.py      # every translation against values/strings*.xml
scripts/emu.sh start && scripts/emu.sh install && scripts/emu.sh smoke   # emulator smoke test
```

Release signing reads `activityplus.storeFile`, `activityplus.storePassword`, `activityplus.keyAlias` and
`activityplus.keyPassword` from `~/.gradle/gradle.properties`, so no key or password lives in the repo.
See the [1.0 product review](docs/research/1.0.md) for design choices, sources and performance checks.

## License

MIT, see [LICENSE](LICENSE). The Bricolage Grotesque font is under the SIL Open Font License, see
[FONT-LICENSE-OFL.txt](FONT-LICENSE-OFL.txt).

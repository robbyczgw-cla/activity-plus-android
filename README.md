<p align="center"><img src="docs/media/banner.png" alt="Activity+ for Android: which app is responsible, and what to do about it" width="900"></p>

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

**A system monitor for Android that tells you which app is responsible, and what to do about it.**

The Android sibling of [Activity+ for Mac](https://github.com/robbyczgw-cla/activity-plus). Your battery drains
overnight, the phone gets warm, storage is full: Activity+ names the app behind it and takes you to the Android
screen that fixes it. It never closes apps or deletes anything on its own, has no internet permission, and keeps
everything on the phone. Native Kotlin and Jetpack Compose, Android 10 or later, in eight languages.

<p align="center">
  <img src="docs/media/overview.png" alt="Overview with a verdict and live cards" width="200">&nbsp;
  <img src="docs/media/apps.png" alt="Apps: battery, screen time, data and storage per app" width="200">&nbsp;
  <img src="docs/media/battery.png" alt="Battery in watts, current and voltage" width="200">&nbsp;
  <img src="docs/media/wakeups.png" alt="Who woke the phone: wakeups and wakelocks per app" width="200">
</p>

## Download

- **APK** from [activityplus.xyz](https://activityplus.xyz/#android) or the [GitHub releases](https://github.com/robbyczgw-cla/activity-plus-android/releases),
  each with its SHA-256.
- **Updates** with [Obtainium](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/robbyczgw-cla/activity-plus-android),
  straight from the GitHub releases.
- Signing certificate SHA-256: `07:38:FA:A1:25:50:6A:DD:65:72:8D:08:7D:DB:AE:79:CB:A8:C2:AD:87:B3:96:C0:CC:8D:15:03:32:51:C3:C1`

After installing, Activity+ asks for usage access (to see apps) and notifications (for the live status).
The [setup guide](docs/SETUP.md) explains everything else, including how to keep it measuring on phones
that stop apps in the background.

## What it does

### Which app is responsible
- **Overview** with a verdict that names one app and the next step, and live cards in the Mac colors.
- **Night check** every morning: did the phone sleep well? Deep sleep, Doze and drain against your usual nights,
  and who is to blame: an app, Android itself, or a weak signal.
- **Since the update**: what changed for an app after it was updated.
- **Apps**: battery (measured while on screen), screen time, data with the background share, storage and **interrupting notifications**,
  one row per app, with "unusual for this app" and an **App report card (A–F)** in every app's details (shareable as image or text).
- **Inside System & Play Services**: what really kept the phone awake behind "Android System" and "Google Play Services", in plain words (computer grant).
- **System update**: battery, sleep and heat before and after an Android update or security patch.
- **New apps check-in**: what a new app does in the background after its first three days.
- **Who interrupts you**: notifications that made a sound, vibrated or popped up per app, and how often the screen came on right after (from Android's usage events, no notification access).
- **Crashes and exemptions**: apps that crashed or froze recently, and apps allowed to skip battery saving.
- **Why slow?** Plain-language findings, each with a button into the Android screen that fixes it, plus **"I did this"** before-and-after tracking.
- **Weekly report** every Monday: the apps with the most battery, screen time and data against the week before.

### Battery, precisely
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
  <img src="docs/media/history.png" alt="30 days of history" width="200">&nbsp;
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
- **History**: 30 days on the phone, one point per minute, with **event markers** (updates, heat, crashes, your changes); tap a point or event to see what happened.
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
Research behind the design choices: [`docs/research/`](docs/research/).

## License

MIT, see [LICENSE](LICENSE). The Bricolage Grotesque font is under the SIL Open Font License, see
[FONT-LICENSE-OFL.txt](FONT-LICENSE-OFL.txt).

# Changelog

## 1.0.0

- **Overview** now waits for the system check, then shows the result or a read error. Tap today's screen time or data total for the matching app ranking. Memory and network open the corresponding history charts.
- **Find tools** from Overview by typing a symptom or a feature name in any of the eight app languages. The index is local. Tab switches retain filters and search text.
- **Battery planner** estimates the charge left at a chosen time and the average drain allowed to keep a reserve. It says when it uses a learned pattern or assumes that current use continues.
- **History** lets you zoom in on a period, see events, peak battery temperature, screen and charging times, and check for gaps in the minute samples. Statistics use the recorded minutes, including brief peaks. Calendar-day energy totals stay separate.
- **Apps** adds favorites, name and package search, separate mobile and background data rankings, and a separate ranking for service time. The old 80-app cutoff is gone.
- **First run** explains optional permissions and lets you choose foreground-only operation. Start stays visible even on short screens.
- **Performance** improvements include on-demand package sizes, less frequent hardware detail queries while recording in the background, a bounded app icon cache, batched history writes and a shared battery forecast profile.

## 0.8.0

- **A fresher look:** the charge level as a ring on the Battery page, a clearer verdict on the overview, icons on coloured tiles, app lists as one card with a bar that compares the apps, filters on a single line, and a time range switch where the choice is easy to see. The history chart now has a readable scale. Light and dark theme, contrast checked
- **Inside System & Play Services:** breaks down what kept the phone awake inside "Android System" and "Google Play Services" since the last charge: sleep upkeep (Doze), push messages, location, sync, security checks, diagnostics, and jobs of other apps that hide inside the system, with the app's name. Shown as a share of the time on battery; tap an area for the longest wakelocks and the matching settings page. Account names in sync tags are cut off (computer grant)
- **System update:** notices Android versions, security patches and Google Play system updates and compares battery, sleep and heat before and after. The first 3 days, when Android re-optimizes apps, are left out; metrics without enough days are not called unchanged. System updates are also marked on the history chart
- **New apps check-in:** watches a newly installed app for 72 hours, keeps the setup day apart, then says what stands out, or which signals were checked and quiet. An app nothing could be measured for is not called quiet
- **Unusual today, now for data and screen time:** an app that uses far more data than on any measured day becomes a finding (a warning when it is mobile data), with a "normal day" next to it; the Apps page marks unusual data and screen time
- **Two new alerts, at most once per event:** a new app that stands out after its 3 days, and clearly worse values after a system update
- The new Battery cards belong to the groups like all others: they fold when they have nothing to say and can be hidden in Settings
- Export: system updates and screen time per day are part of the ZIP

## 0.7.0

- **Events on the history chart:** app updates, heat throttling, crashes and freezes, and your own "I did this" actions appear as markers on the chart with a list below it; tapping an event highlights that moment on the curve
- **Who interrupts you:** notifications that made a sound, vibrated or popped up, per app, plus how often the screen came on right after — counted from Android's usage events (no notification access, never any message content). Shown on the Apps page, as a sort order, and in "Why slow?" when one app interrupts 50+ times a day
- **App report card (A–F):** every app's detail sheet opens with a mark per category compared against your other apps over the last 7 days (on-screen and background battery, wakeups, background data, storage, crashes, background sensors, interrupting notifications), shareable as an image or text
- **Permanent Pro setup through Shizuku:** set up the read-only permissions once through Shizuku and turn developer options and Shizuku off again afterwards (no PC needed)
- **App crashes and battery-saving exemptions:** see which apps crashed or froze in the last 7 days and which apps may skip battery saving (Doze allowlist)
- **Did it help?** Mark "I did this" on a suggestion to track the before-and-after effect over the next days
- **Self-test:** on-demand data source check (with raw shareable output and last crash log) to see what your phone reports
- **Accuracy & reliability round:** fresh live values immediately after screen-on; "Delete history" clears every history database off the main thread; fuel-gauge unit learning ignores readings while plugged in; battery-report unit conversion applied to early rows; thermal parser excludes battery voltage and includes NPU; Back button returns to the previous screen; Onboarding shows notification grant state; widgets, contrast, RTL and translations updated across all 8 languages

## 0.6.4

Fixes found by testing on a real phone:
- "Who woke the phone" works on phones with many apps: Android's counters were read for all apps at once, which failed on a phone with over 300 apps, so the card stayed empty. They are now read in portions.
- Apps that really woke or held the phone lead that list, not an app in use with a lot of CPU and no wakeup
- Background battery: some phones write impossible values into Android's battery report (a vivo X300 wrote tens of billions of mAh for Wi-Fi and for every app using it, next to a normal total). Those rows are left out and the card says how many apps are missing, instead of treating the whole report as being in an unknown unit. The "other unit" of 0.6.2 was most likely the same fault.
- Planned for tonight: on phones that hand out no alarm list, the card shows the background jobs and says that alarms are missing, instead of only an error; it never claims a quiet night then

## 0.6.3

Fixes from two independent code reviews:
- Units decided once per phone: the fuel gauge's current and charge counter (small µA currents were read 1000× too big, e.g. 4 mA as 4 A), and the battery report's unit (confirmed only when two reports agree, never guessed; stored history converted exactly once). Until confirmed, the cards show each app's share instead of wrong mAh
- Import no longer crashes when the phone already has data; imports are size-limited and absurd values are skipped
- No more hangs: widgets refresh off the main thread, the live service starts in time, every system report has a deadline
- Honest wording: Android's per-app figure is total use (on screen and in the background); "most battery was used while X was on screen"; wakelock time is a sum; "Long wakelocks" instead of a verdict on Google's limit; an unreadable alarm report says so instead of "nothing planned"; cards that fail to load say so
- Night check: background intervals are clipped to the night, and an app is blamed only with wakeups too
- A shared report image is a new file each time

## 0.6.2

- Battery per app shows real mAh on phones whose battery report uses another unit: a vivo X300 on Android 16 reported "285078419 mAh" for YouTube, apparently microcoulombs (3.6 million per mAh). Activity+ now reads the unit from the report itself (its computed total against the charge the battery really lost, or its stated capacity), remembers it for the phone, and converts once the history already stored in the wrong unit

## 0.6.1

- "Since the update" no longer shows absurd factors ("8066270× as much") when an app used next to nothing before: Android reports idle apps with crumbs of a milliamp hour, and the finding now names the new amount instead ("now uses about 20 mAh a day in the background"); increases beyond 20× are told the same way
- The throttling finding gives advice that fits any app, not only games

## 0.6.0

- Today at a glance: the Battery screen opens with what matters now, then its cards in groups (Now, Last night, Apps, Charging and health, Planned and background); cards with nothing to say fold into one line with the reason; any card can be hidden in Settings. The Overview is shorter
- No silent gaps: every card says why it is empty and when that changes (no grant, too little history, not on this phone)
- Activity+ itself: its own CPU time, wakeups and wakelocks from Android's counters, and what runs in the background; heavy reports no longer run in Doze and wait for the screen when it is off
- Landscape, tablets and foldables: navigation on the side and two columns of cards
- Import: bring your history to a new phone from an export ZIP (merged, nothing overwritten)
- Accessibility: TalkBack reads charts and values, large text no longer clips, bigger touch targets, better contrast
- Translations reviewed in all languages

## 0.5.0

- Night check: every morning, did the phone sleep well? Deep sleep share, when deep Doze started, drain per hour against your usual nights, and a verdict with the next step: an app kept the phone awake (named with the grant), Android itself did not reach deep sleep, or the drain was high despite deep sleep (e.g. a weak signal). The last 14 nights at a glance
- "Above Google's limit": apps that keep the phone awake for 2 hours or more, as Google Play counts it, get a badge and a finding
- Planned for tonight: which app has set alarms and background jobs for the coming night, and which exact alarms ignore Doze (computer grant or Shizuku)
- Sensor log: which app used location, camera, microphone, body sensors or nearby devices, when, and whether in the background (computer grant)
- Since the update: what changed for an app after an update (background battery, wakeups, data, storage)
- Heat and throttling: when Android slowed the phone down because of heat, and which app was on screen; heat per app
- Time remaining by your pattern, charging habits with advice and a battery ageing forecast, and the cost per hour of use per app
- Share a report as text or image, export your data as CSV/JSON in a ZIP, and two new widgets: night check and a 6-hour history graph
- With the computer grant Activity+ now also reads Android's read-only reports on app ops, alarms, jobs, thermal state and Doze

## 0.4.0

- Who woke the phone: wakeups, wakelocks, CPU time and jobs per app from Android's own counters, for today and last night, with an "unusual" badge, a 7-day view in each app's details and a line in the "Last night" card
- Battery passport: Android's state of health, manufacturing and first-use date, charging policy (e.g. limited to 80 %), original or replaced part, cycles per month, compared with Activity+'s own capacity measurement; each row only where the phone reports it
- Where the power goes: power per component (display, CPU, GPU, mobile radio …) from Android's power monitors on Android 15 and newer, as averages for the last hour and today; live values where the phone allows exact readings
- Charging as a Live Update on Android 16: level, power and "full at" in the status bar and on the lock screen while charging
- The pro mode can grant Activity+ two more read permissions (BATTERY_STATS, and where the phone knows it ACCESS_FINE_POWER_MONITORS), with one tap through Shizuku or with the computer line
- Status notification: long labels end with "…" instead of running into the next column

## 0.3.0

- Storage page (tap the storage card on the overview):
  - Breakdown: apps and their data, images, videos, audio, system and other, free
  - Growth per app over 7 and 30 days, unusual growth, and "storage full in about N days" from a daily snapshot (90 days)
  - Caches: total and the biggest apps, with a link to clear them in app info
  - Unused apps: not opened for 30, 60 or 90 days, with their size and an uninstall button (Android asks first)
  - Check media (asks for photo, video and audio access only when you use it): largest videos, screenshots and messenger media, old large files, duplicates; deleting goes through Android's own dialog
  - Storage speed test: sequential write and read, random reads
- "Storage used" as a status bar and widget value

## 0.2.0

- Background battery per app, automatically: with the computer grant Activity+ reads Android's battery report when you plug in, each morning and every 3 hours on battery, and keeps 30 days per app; a "Last night" card in the morning, "Background today" on the Battery screen, a 7-day line and an "unusual" badge in each app's details
- Charging: alarms at 80–95 %, when full and when the battery gets warm while charging; a 30-second charger and cable test with a saved list; the battery's measured capacity as a trend over months
- Weekly report every Monday: top apps by battery, screen time and data against the week before, screen-off drain, charge sessions
- "Measuring was interrupted": when the phone maker stops Activity+ in the background, a card shows the setting for your phone and can exempt Activity+ from battery optimization
- VPN apps such as Tailscale are no longer reported as "working in the background"
- The battery report is read with `dumpsys batterystats -c`, which only reads (no per-app CPU time in it)

## 0.1.2

- Measure precisely: with the computer grant in place, a running Shizuku can now be allowed too, for memory and CPU per app

## 0.1.1

- Choose the app's language on the first screen and in settings (Android 13+); the phone's language stays the default

## 0.1.0

First release.

- Overview with a verdict that names one app and the next step; live cards for battery, memory, network, storage, CPU clock and temperature
- Apps: battery (measured while on screen), screen time, data with the background share and storage per app; "unusual for this app"; app info one tap away
- Battery: power averaged and live, current next to voltage, percent per hour, time to full or empty, charge speed and charger offer, sessions from plug to unplug, Android's health next to the measured capacity, battery by app today
- History: 30 days on the phone, the app on screen at every point
- Why slow?: plain-language findings with a button into the right Android screen
- Hardware: device, chip with live clock per core, GPU, RAM split and pressure, storage volumes, display modes and HDR, Wi-Fi, cameras, Widevine level, hardware decoders, features, sensors
- Status bar: a live value as the icon, up to eight values in the notification, Quick Settings tile, alerts that name the cause
- Widgets: one value, a panel with six values and today's top battery app, a battery ring
- Pro mode on demand: battery per app since the last charge (background included), memory and CPU per app, through Shizuku or a one-time computer grant; only three read-only reports
- No internet permission; English, German, French, Spanish, Italian, Portuguese (Brazil), Japanese, Simplified Chinese

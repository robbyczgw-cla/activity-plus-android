# Roadmap

## 0.1.0 (09.10.2026)
- Overview with verdict, Apps, Battery, History, Why slow?, Settings; live status notification with the
  value as status bar icon; Quick Settings tile; alerts (heat, storage, weak charger, power-hungry app)
- Precise battery with sessions, widgets, hardware page, RAM split, pro mode on demand (Shizuku or computer grant)
- No internet permission; eight languages; tested in the Android 15 emulator

## 0.2.0 (09.10.2026)
- Background battery per app every day with the computer grant; charge alarms, charger test, capacity trend; weekly report; interrupted-measuring card; VPN apps not flagged

## 0.3.0 (10.10.2026)
- Storage page: breakdown, growth and forecast, caches, unused apps, media check with duplicates, speed test

## 0.4.0 (18.10.2026)
- Wakeups and wakelocks per app, battery passport, power per component, charging as a Live Update; optional read grants

## 0.5.0 (19.10.2026)
- Night check, Google's wakelock limit, planned alarms and jobs, sensor log, since the update, heat and throttling, forecast by pattern, charging habits, cost per hour, share/export, two widgets

## 0.6.0 (21.10.2026)
- Today at a glance, grouped and foldable cards, no silent gaps, Activity+'s own cost, landscape/tablet, import, accessibility, reviewed translations

## 0.6.1 to 0.6.3 (28.10.2026)
- "Since the update" without absurd factors; the battery report's unit read from the report; fixes from two code reviews (units decided once per phone, import, no hangs, honest wording)

## 0.6.4 (07.11.2026)
- Fixes from tests on a real phone: counters read in portions, real wakers first, impossible rows of the battery report left out, jobs when the alarm list is hidden

## 0.7.0 (10.12.2026)
- Events on the history chart (updates, heat, crashes, tracked actions), "Who interrupts you" (interrupting notifications), App report card (A–F, shareable as image or text), permanent Pro setup through Shizuku, app crashes and battery-saving exemptions, "Did it help?" action tracking, on-demand self-test, and a broad accuracy and reliability cleanup

## 0.8.0 (23.12.2026)
- Inside System & Play Services, system update before/after, 72-hour check-in for new apps with a notification, "unusual today" for data and screen time
- Visual overhaul: charge ring, clearer overview, grouped app list with bars, one-line filters, readable chart scale

## 1.0.0 (29.12.2026)
- Offline tool search, daily shortcuts, optional background recording at first launch
- Battery planner, adjustable history window, app search and favorites, separate data and service rankings
- Fewer repeated hardware and package queries, batched history writes and faster profile calculation

## Next
- [ ] Test on real phones (fuel gauge sign and units differ per vendor; per-core clocks; thermal headroom)
- [ ] Publish: IzzyOnDroid, F-Droid (draft metadata in docs/fdroid)
- [ ] Real-device check of the maker settings texts (vivo, Xiaomi, Samsung, OnePlus) in all languages

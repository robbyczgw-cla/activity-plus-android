package xyz.activityplus.android.data

import android.content.Context
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.DrainTracker
import xyz.activityplus.android.core.NightCheck
import xyz.activityplus.android.core.OsUpdate
import xyz.activityplus.android.core.Thermal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Checks whether the phone's OS build changed and, when an update happened within the last
 * [OsUpdate.RECENT_DAYS] days, gathers daily battery, sleep and thermal metrics from Activity+'s
 * existing stores and runs [OsUpdate.compare]. Blocking: call off the main thread.
 */
object OsUpdateLoader {
    data class Loaded(val current: OsUpdate.BuildInfo, val verdict: OsUpdate.Verdict?)

    private const val DAY_MS = 86_400_000L
    private const val CACHE_MS = 10 * 60_000L
    private const val MIN_SCREEN_ON_SECONDS = 15 * 60.0
    private const val MIN_SCREEN_ON_SAMPLES = 15
    private const val MIN_SCREEN_OFF_MS = 2 * 3_600_000L
    private const val MAX_SAMPLE_GAP_MS = 14 * 3_600_000L

    @Volatile private var cached: Pair<Long, Loaded>? = null

    /** After "Delete history" or an import: cached verdicts no longer match the stores. */
    fun forget() { cached = null }

    fun load(context: Context, now: Long = System.currentTimeMillis()): Loaded {
        cached?.takeIf { now - it.first < CACHE_MS && it.first <= now }?.let { return it.second }
        return compute(context, now).also { cached = now to it }
    }

    private fun compute(context: Context, now: Long): Loaded {
        val current = OsUpdateStore.currentBuild(context)
        val store = OsUpdateStore.get(context)
        store.recordIfChanged(current, now)

        val event = OsUpdate.pick(store.between(now - OsUpdate.RECENT_DAYS * DAY_MS, now)) ?: return Loaded(current, null)
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val updateDay = Instant.ofEpochMilli(event.timeMillis).atZone(zone).toLocalDate()
        val daysSince = ChronoUnit.DAYS.between(updateDay, today).toInt().coerceAtLeast(0)
        if (daysSince < OsUpdate.SETTLE_DAYS) {
            return Loaded(current, OsUpdate.Verdict.Settling(event, daysSince))
        }

        val fromDay = updateDay.minusDays(OsUpdate.BEFORE_DAYS.toLong())
        val toDay = minOf(today.minusDays(1), updateDay.plusDays(OsUpdate.AFTER_DAYS.toLong()))
        val days = gatherDays(context, fromDay, toDay, now, zone)
        return Loaded(current, OsUpdate.compare(event, days, today, zone))
    }

    private fun gatherDays(
        context: Context,
        fromDay: LocalDate,
        toDay: LocalDate,
        now: Long,
        zone: ZoneId,
    ): Map<String, OsUpdate.DayMetrics> {
        if (toDay.isBefore(fromDay)) return emptyMap()

        val fromStr = fromDay.toString()
        val toStr = toDay.toString()
        val fromMillis = fromDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val toEndMillis = toDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val app = ActivityPlusApp.instance
        val battery = app.monitor.latest.value?.battery ?: app.monitor.batteryNow()
        val capacityMah = battery?.capacityMah?.takeIf { it > 0 }
        val voltageV = battery?.voltageV?.takeIf { it > 0 }
        val capacityMwh = if (capacityMah != null && voltageV != null) capacityMah * voltageV else null

        val measuredDays = HashSet<String>()

        // 1) app_energy: pooled screen-on power (mW) and charge-counter screen-off energy per day.
        val energyOnMwh = HashMap<String, Double>()
        val energyOnSec = HashMap<String, Double>()
        val energyOffMwh = HashMap<String, Double>()
        val energyOffSec = HashMap<String, Double>()
        app.history.forEachEnergyRow { day, pkg, mwh, seconds ->
            if (day < fromStr || day > toStr || seconds <= 0) return@forEachEnergyRow
            measuredDays += day
            if (pkg == DrainTracker.SCREEN_OFF) {
                energyOffMwh[day] = (energyOffMwh[day] ?: 0.0) + mwh
                energyOffSec[day] = (energyOffSec[day] ?: 0.0) + seconds
            } else {
                energyOnMwh[day] = (energyOnMwh[day] ?: 0.0) + mwh
                energyOnSec[day] = (energyOnSec[day] ?: 0.0) + seconds
            }
        }

        // 2) minute samples: fallback screen-on power and level-based screen-off drain per day.
        val sampleOnSum = HashMap<String, Double>()
        val sampleOnCount = HashMap<String, Int>()
        val sampleOffDrop = HashMap<String, Double>()
        val sampleOffMs = HashMap<String, Long>()
        var prev: HistoryStore.Row? = null
        app.history.forEachSample(fromMillis, toEndMillis - 1) { row ->
            val day = Instant.ofEpochMilli(row.ts).atZone(zone).toLocalDate().toString()
            measuredDays += day
            if (!row.charging && row.screenOn && row.powerMw != null && row.powerMw < 0) {
                sampleOnSum[day] = (sampleOnSum[day] ?: 0.0) + (-row.powerMw)
                sampleOnCount[day] = (sampleOnCount[day] ?: 0) + 1
            }
            val p = prev
            if (p != null && !p.charging && !row.charging && !p.screenOn && row.level <= p.level) {
                val dt = row.ts - p.ts
                val drop = p.level - row.level
                if (dt in 1L..MAX_SAMPLE_GAP_MS && drop <= 0.5) {
                    apportionByDay(p.ts, row.ts, zone) { d, partMs ->
                        if (d in fromStr..toStr) {
                            sampleOffMs[d] = (sampleOffMs[d] ?: 0L) + partMs
                            sampleOffDrop[d] = (sampleOffDrop[d] ?: 0.0) + drop * partMs / dt
                        }
                    }
                }
            }
            prev = row
        }

        // 3) NightStore: overnight deep sleep share and overnight drain per hour.
        val nightDeep = HashMap<String, Double>()
        val nightDrain = HashMap<String, Double>()
        NightStore.ifExists(context)?.let { nightStore ->
            val spans = nightStore.spans(NightCheck.window(fromDay, zone).first - NightCheck.MAX_GAP_MS, toEndMillis)
            var d = fromDay
            while (!d.isAfter(toDay)) {
                val night = NightCheck.pick(spans, d, zone)
                if (night != null) {
                    val m = NightCheck.measure(night, capacityMah)
                    if (m.asleepMs >= NightCheck.MIN_NIGHT_MS) {
                        val key = d.toString()
                        measuredDays += key
                        nightDeep[key] = m.deepShare
                        nightDrain[key] = m.drainPerHour
                    }
                }
                d = d.plusDays(1)
            }
        }

        // 4) ThermalStore: throttled minutes per day.
        val throttledMin = HashMap<String, Double>()
        val thermal = ThermalStore.ifExists(context)
        thermal?.let { thermalStore ->
            val episodes = Thermal.since(Thermal.episodes(thermalStore.events(0), now), fromMillis)
            for (ep in episodes) {
                val start = maxOf(ep.startMillis, fromMillis)
                val end = minOf(ep.endMillis, toEndMillis)
                if (end <= start) continue
                apportionByDay(start, end, zone) { d, partMs ->
                    if (d in fromStr..toStr) {
                        measuredDays += d
                        throttledMin[d] = (throttledMin[d] ?: 0.0) + partMs / 60_000.0
                    }
                }
            }
        }

        val out = HashMap<String, OsUpdate.DayMetrics>(measuredDays.size)
        for (day in measuredDays) {
            val onSec = energyOnSec[day] ?: 0.0
            val screenOnMw = when {
                onSec >= MIN_SCREEN_ON_SECONDS -> (energyOnMwh[day] ?: 0.0) / (onSec / 3600.0)
                (sampleOnCount[day] ?: 0) >= MIN_SCREEN_ON_SAMPLES -> sampleOnSum[day]!! / sampleOnCount[day]!!
                else -> null
            }

            val offSec = energyOffSec[day] ?: 0.0
            val offMs = sampleOffMs[day] ?: 0L
            val screenOffPercentPerHour = when {
                capacityMwh != null && offSec * 1000.0 >= MIN_SCREEN_OFF_MS ->
                    ((energyOffMwh[day] ?: 0.0) / capacityMwh) * 100.0 / (offSec / 3600.0)
                offMs >= MIN_SCREEN_OFF_MS ->
                    (sampleOffDrop[day] ?: 0.0) * 100.0 / (offMs / 3_600_000.0)
                else -> null
            }

            out[day] = OsUpdate.DayMetrics(
                day = day,
                screenOnMw = screenOnMw,
                screenOffPercentPerHour = screenOffPercentPerHour,
                nightDeepShare = nightDeep[day],
                nightDrainPerHour = nightDrain[day],
                throttledMinutes = if (thermal != null) throttledMin[day] ?: 0.0 else null,
            )
        }
        return out
    }

    /** Splits the interval [[startMillis], [endMillis]) across local calendar days. */
    private fun apportionByDay(startMillis: Long, endMillis: Long, zone: ZoneId, block: (day: String, partMs: Long) -> Unit) {
        var cursor = startMillis
        while (cursor < endMillis) {
            val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val dayEnd = minOf(endMillis, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val part = dayEnd - cursor
            if (part > 0) block(date.toString(), part)
            cursor = dayEnd
        }
    }
}

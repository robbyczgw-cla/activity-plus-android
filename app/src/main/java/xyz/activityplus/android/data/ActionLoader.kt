package xyz.activityplus.android.data

import android.content.Context
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import xyz.activityplus.android.core.ActionEffect
import xyz.activityplus.android.core.ChargeUnit
import xyz.activityplus.android.core.NightCheck
import xyz.activityplus.android.core.WakeLimit

/** Reads only existing history, when a comparison is displayed. */
object ActionLoader {
    data class Comparison(val action: ActionLog.Action, val results: Map<ActionEffect.Metric, ActionEffect.Result>, val updated: Boolean)
    fun load(context: Context, now: Long = System.currentTimeMillis()): List<Comparison> {
        if (!ActionLog.exists(context)) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return ActionLog.get(context).all(now).map { action ->
            // A finished action keeps its comparison: the days it was made from leave the stores after a month.
            action.result?.let { saved ->
                runCatching { decode(action, saved) }.getOrNull()?.let { return@map it }
            }
            val date = Instant.ofEpochMilli(action.time).atZone(zone).toLocalDate()
            val w = ActionEffect.windows(date, today)
            val from = w.before.first()
            val to = (w.after.lastOrNull() ?: date.toString())
            val days = (w.before + w.after)
            val series = mutableMapOf<ActionEffect.Metric, Map<String, Double>>()
            val pkg = action.pkg
            if (pkg != null && BackgroundStore.exists(context)) {
                val store = BackgroundStore.get(context)
                if (!ChargeUnit.implausible(store.maxDayMah(), null)) {
                    val values = store.series(pkg, from, to)
                    series[ActionEffect.Metric.BACKGROUND] = store.measuredDays(from, to).associateWith { values[it] ?: 0.0 }
                }
            }
            if (pkg != null && WakeupStore.exists(context)) {
                val all = WakeupStore.get(context).allSeries(from, to)
                val measured = WakeLimit.measuredDays(all, days)
                val mine = all[pkg].orEmpty()
                series[ActionEffect.Metric.WAKEUPS] = measured.associateWith { mine[it]?.wakeups?.toDouble() ?: 0.0 }
                series[ActionEffect.Metric.WAKELOCK] = measured.associateWith { mine[it]?.wakelockMs?.toDouble() ?: 0.0 }
            }
            var updated = false
            if (UpdateLog.exists(context)) {
                val log = UpdateLog.get(context)
                if (pkg != null) {
                    val measured = log.netDays(from, to)
                    val values = log.netByDay(from, to)[pkg].orEmpty()
                    series[ActionEffect.Metric.WIFI] = measured.associateWith { values[it]?.first?.toDouble() ?: 0.0 }
                    series[ActionEffect.Metric.MOBILE] = measured.associateWith { values[it]?.second?.toDouble() ?: 0.0 }
                    val start = LocalDate.parse(from).atStartOfDay(zone).toInstant().toEpochMilli()
                    val end = LocalDate.parse(to).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    updated = log.events(start).any { it.pkg == pkg && it.timeMillis < end }
                }
            }
            if (action.kind == "NIGHT" && NightStore.exists(context)) {
                val start = LocalDate.parse(from).minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = LocalDate.parse(to).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val spans = NightStore.get(context).spans(start, end).filter { NightCheck.isValid(it) }
                val measured = days.mapNotNull { day ->
                    val picked = NightCheck.pick(spans, LocalDate.parse(day), zone) ?: return@mapNotNull null
                    if (picked.any { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate() == date }) return@mapNotNull null
                    if (picked.sumOf { it.durationMs } < NightCheck.MIN_NIGHT_MS) return@mapNotNull null
                    day to NightCheck.measure(picked, null)
                }.toMap()
                series[ActionEffect.Metric.DRAIN] = measured.mapValues { it.value.drainPerHour }
                series[ActionEffect.Metric.DEEP_SLEEP] = measured.mapValues { it.value.deepShare }
            }
            val comparison = Comparison(action, metrics(action).associateWith { ActionEffect.compare(it, series[it].orEmpty(), w) }, updated)
            if (w.after.size >= xyz.activityplus.android.core.SinceUpdate.AFTER_DAYS && comparison.results.values.all { it is ActionEffect.Result.Compared }) {
                ActionLog.get(context).finish(action.id, encode(comparison))
            }
            comparison
        }
    }
    /** The metrics this version knows; a name written by another version is left out, when comparing and when reading back. */
    private fun metrics(action: ActionLog.Action): List<ActionEffect.Metric> =
        action.metrics.mapNotNull { name -> ActionEffect.Metric.entries.firstOrNull { it.name == name } }

    private fun encode(c: Comparison): String {
        val values = JSONObject()
        c.results.forEach { (metric, result) ->
            result as ActionEffect.Result.Compared
            values.put(metric.name, JSONObject().put("before", result.before).put("after", result.after).put("outcome", result.outcome.name))
        }
        return JSONObject().put("updated", c.updated).put("values", values).toString()
    }
    private fun decode(action: ActionLog.Action, saved: String): Comparison {
        val json = JSONObject(saved)
        val values = json.getJSONObject("values")
        val results = metrics(action).associateWith { metric ->
            val value = values.getJSONObject(metric.name)
            ActionEffect.Result.Compared(value.getDouble("before"), value.getDouble("after"), ActionEffect.Outcome.valueOf(value.getString("outcome")))
        }
        return Comparison(action, results, json.getBoolean("updated"))
    }
}

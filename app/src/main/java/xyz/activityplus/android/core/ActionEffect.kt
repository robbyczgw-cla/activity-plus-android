package xyz.activityplus.android.core

import java.time.LocalDate

/** A comparison of completed days, not evidence that the action caused the change. */
object ActionEffect {
    enum class Metric(val minDelta: Double, val higherIsBetter: Boolean = false) {
        BACKGROUND(SinceUpdate.Metric.BACKGROUND.minDelta), WAKEUPS(SinceUpdate.Metric.WAKEUPS.minDelta),
        WAKELOCK(SinceUpdate.Metric.WAKELOCK.minDelta), MOBILE(SinceUpdate.Metric.MOBILE.minDelta),
        WIFI(SinceUpdate.Metric.WIFI.minDelta), DRAIN(0.5), DEEP_SLEEP(0.1, true),
    }
    enum class Outcome { BETTER, NO_CHANGE, WORSE }
    sealed interface Result {
        data class Waiting(val daysAfter: Int, val missingBefore: Boolean, val missingAfter: Boolean) : Result
        data class Compared(val before: Double, val after: Double, val outcome: Outcome) : Result
    }

    /**
     * What a finding can be compared on. Without the grant or Shizuku the battery report's values are
     * never measured, so they are left out instead of waiting for them forever.
     */
    fun metrics(kind: String, pro: Boolean): List<Metric> = allMetrics(kind).filter { pro || it !in PRO_ONLY }

    private val PRO_ONLY = setOf(Metric.BACKGROUND, Metric.WAKEUPS, Metric.WAKELOCK)

    private fun allMetrics(kind: String): List<Metric> = when (kind) {
        "BACKGROUND_DATA", "UNUSUAL_DATA" -> listOf(Metric.MOBILE, Metric.WIFI)
        "WAKELOCK_LIMIT", "DOZE_ALARM" -> listOf(Metric.WAKEUPS, Metric.WAKELOCK)
        "NIGHT" -> listOf(Metric.DRAIN, Metric.DEEP_SLEEP, Metric.WAKEUPS, Metric.WAKELOCK)
        "BACKGROUND_SERVICE", "TOP_DRAIN_APP", "SCREEN_OFF_DRAIN", "BACKGROUND_LOCATION", "SINCE_UPDATE" ->
            listOf(Metric.BACKGROUND, Metric.WAKEUPS, Metric.WAKELOCK)
        else -> emptyList()
    }

    fun windows(action: LocalDate, today: LocalDate): SinceUpdate.Windows {
        val before = (SinceUpdate.BEFORE_DAYS downTo 1).map { action.minusDays(it.toLong()).toString() }
        val end = minOf(today.minusDays(1), action.plusDays(SinceUpdate.AFTER_DAYS.toLong()))
        val after = generateSequence(action.plusDays(1)) { it.plusDays(1) }.takeWhile { it <= end }.map { it.toString() }.toList()
        return SinceUpdate.Windows(before, after)
    }

    fun compare(metric: Metric, series: Map<String, Double>, windows: SinceUpdate.Windows): Result {
        val before = windows.before.mapNotNull { series[it]?.takeIf { v -> v.isFinite() && v >= 0 } }
        val after = windows.after.mapNotNull { series[it]?.takeIf { v -> v.isFinite() && v >= 0 } }
        if (windows.after.size < SinceUpdate.MIN_DAYS || before.isEmpty() || after.size < SinceUpdate.MIN_DAYS)
            return Result.Waiting(windows.after.size, before.isEmpty(), after.size < SinceUpdate.MIN_DAYS)
        val b = SinceUpdate.median(before)
        val a = SinceUpdate.median(after)
        val direction = SinceUpdate.dailyDirection(metric.minDelta, before, after)
        val outcome = if (direction == null) Outcome.NO_CHANGE
            else if ((direction == SinceUpdate.Direction.UP) == metric.higherIsBetter) Outcome.BETTER else Outcome.WORSE
        return Result.Compared(b, a, outcome)
    }
}

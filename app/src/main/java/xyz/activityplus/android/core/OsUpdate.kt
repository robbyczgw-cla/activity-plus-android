package xyz.activityplus.android.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * "Since the OS update": detects Android version upgrades, monthly security patches, system build
 * updates and Google Play system updates, then compares daily battery, sleep and heat medians from
 * the days before against the settled days after. Pure Kotlin; no Android types.
 *
 * No cause is claimed: an update is only a timestamp on the phone's timeline, and the first few days
 * after an update are marked as settling while Android finishes background optimization and re-indexing.
 */
object OsUpdate {
    data class BuildInfo(
        val fingerprint: String,
        val release: String,
        val securityPatch: String,
        val buildId: String,
        val playSystemCode: Long? = null,
    )

    enum class Kind { ANDROID_VERSION, SECURITY_PATCH, SYSTEM_BUILD, PLAY_SYSTEM }

    data class Event(
        val timeMillis: Long,
        val kind: Kind,
        val oldValue: String?,
        val newValue: String,
        val fingerprint: String,
        val release: String,
        val securityPatch: String,
        val buildId: String,
    )

    /** One calendar day's device-wide battery, sleep and thermal readings. */
    data class DayMetrics(
        val day: String,
        val screenOnMw: Double? = null,
        val screenOffPercentPerHour: Double? = null,
        val nightDeepShare: Double? = null,
        val nightDrainPerHour: Double? = null,
        /** Null when the throttling log was not kept, which is not the same as a cool day. */
        val throttledMinutes: Double? = null,
    )

    enum class Metric { SCREEN_POWER, SCREEN_OFF_DRAIN, NIGHT_DRAIN, NIGHT_DEEP_SLEEP, HEAT_THROTTLE }

    data class Delta(
        val metric: Metric,
        val before: Double,
        val after: Double,
        val worse: Boolean,
    )

    sealed interface Verdict {
        val event: Event

        /** Days 0..2 after the update: post-update background optimization and re-indexing still settling. */
        data class Settling(override val event: Event, val daysSince: Int) : Verdict

        /** Fewer than 3 measured days before the update, so there is no baseline. */
        data class TooLittleBefore(override val event: Event, val beforeDays: Int) : Verdict

        /** Settled, but no single metric was measured on enough days both before and after: nothing can be said yet. */
        data class TooLittleAfter(override val event: Event) : Verdict

        /**
         * At least one metric has enough days on both sides. [deltas] changed clearly, [steady] did not;
         * a metric in neither list was not measured often enough, and the card must not call it unchanged.
         */
        data class Compared(
            override val event: Event,
            val beforeDays: Int,
            val afterDays: Int,
            val deltas: List<Delta>,
            val steady: List<Metric>,
        ) : Verdict
    }

    /**
     * Days before the update that form the baseline, and the last day after it that counts. The update day
     * itself is mixed, and the [SETTLE_DAYS] are not typical, so neither is part of the comparison.
     */
    const val BEFORE_DAYS = 7
    const val AFTER_DAYS = 14

    /** Days 0..2 after an update are treated as settling while post-update background work completes. */
    const val SETTLE_DAYS = 3

    /** Minimum measured days required on each side before comparing medians. */
    const val MIN_BEFORE_DAYS = 3
    const val MIN_AFTER_DAYS = 2

    /** Recent window for surfacing an OS update comparison (stores keep 30 days of history). */
    const val RECENT_DAYS = 21

    private const val SCREEN_POWER_REL = 0.20
    private const val SCREEN_POWER_ABS = 250.0
    private const val DRAIN_REL = 0.30
    private const val DRAIN_ABS = 0.4
    private const val NIGHT_DEEP_ABS = 0.10
    private const val HEAT_REL = 0.50
    private const val HEAT_ABS = 5.0
    private const val EPS = 1e-9

    /**
     * Compares [previous] and [current] system build snapshots. Returns null on first observation
     * ([previous] == null) or when nothing changed. Prioritizes:
     * [Kind.ANDROID_VERSION] > [Kind.SECURITY_PATCH] > [Kind.SYSTEM_BUILD] > [Kind.PLAY_SYSTEM].
     */
    fun detect(previous: BuildInfo?, current: BuildInfo, nowMillis: Long): Event? {
        if (previous == null) return null
        val match: Triple<Kind, String?, String>? = when {
            previous.release != current.release && current.release.isNotBlank() ->
                Triple(Kind.ANDROID_VERSION, previous.release.ifBlank { null }, current.release)
            previous.securityPatch != current.securityPatch && current.securityPatch.isNotBlank() ->
                Triple(Kind.SECURITY_PATCH, previous.securityPatch.ifBlank { null }, current.securityPatch)
            previous.buildId != current.buildId && current.buildId.isNotBlank() ->
                Triple(Kind.SYSTEM_BUILD, previous.buildId.ifBlank { null }, current.buildId)
            previous.fingerprint != current.fingerprint && current.fingerprint.isNotBlank() ->
                Triple(Kind.SYSTEM_BUILD, previous.fingerprint.ifBlank { null }, current.fingerprint)
            previous.playSystemCode != null && current.playSystemCode != null && previous.playSystemCode != current.playSystemCode ->
                Triple(Kind.PLAY_SYSTEM, previous.playSystemCode.toString(), current.playSystemCode.toString())
            else -> null
        }
        return match?.let { (kind, oldVal, newVal) ->
            Event(
                timeMillis = nowMillis,
                kind = kind,
                oldValue = oldVal,
                newValue = newVal,
                fingerprint = current.fingerprint,
                release = current.release,
                securityPatch = current.securityPatch,
                buildId = current.buildId,
            )
        }
    }

    /**
     * The update worth telling about, from [events] in any order: the newest one, but a Google Play system
     * update (monthly, installed silently) never pushes a real Android update off the card.
     */
    fun pick(events: List<Event>): Event? =
        events.filter { it.kind != Kind.PLAY_SYSTEM }.maxByOrNull { it.timeMillis } ?: events.maxByOrNull { it.timeMillis }

    fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        if (sorted.isEmpty()) return 0.0
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /**
     * Compares medians of [days] over up to [BEFORE_DAYS] days before the update
     * (`updateDay - 7..updateDay - 1`) against up to [AFTER_DAYS] complete days after
     * (`updateDay + 3..min(today - 1, updateDay + 14)`): the update day is mixed, and the settling days
     * would blame the update for Android's own one-time clean-up.
     */
    fun compare(event: Event, days: Map<String, DayMetrics>, today: LocalDate, zone: ZoneId): Verdict {
        val updateDay = Instant.ofEpochMilli(event.timeMillis).atZone(zone).toLocalDate()
        val daysSince = ChronoUnit.DAYS.between(updateDay, today).toInt().coerceAtLeast(0)
        if (daysSince < SETTLE_DAYS) return Verdict.Settling(event, daysSince)

        val beforeKeys = (BEFORE_DAYS downTo 1).map { updateDay.minusDays(it.toLong()).toString() }
        val beforeDays = beforeKeys.mapNotNull { days[it] }
        if (beforeDays.size < MIN_BEFORE_DAYS) return Verdict.TooLittleBefore(event, beforeDays.size)

        val lastAfter = minOf(today.minusDays(1), updateDay.plusDays(AFTER_DAYS.toLong()))
        val afterKeys = generateSequence(updateDay.plusDays(SETTLE_DAYS.toLong())) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastAfter) }
            .map { it.toString() }
            .toList()
        val afterDays = afterKeys.mapNotNull { days[it] }

        val deltas = ArrayList<Delta>()
        val steady = ArrayList<Metric>()
        for (metric in Metric.entries) {
            val before = beforeDays.mapNotNull { it.value(metric) }
            val after = afterDays.mapNotNull { it.value(metric) }
            if (before.size < MIN_BEFORE_DAYS || after.size < MIN_AFTER_DAYS) continue
            val delta = delta(metric, median(before), median(after))
            if (delta != null) deltas += delta else steady += metric
        }
        if (deltas.isEmpty() && steady.isEmpty()) return Verdict.TooLittleAfter(event)

        // Regressions first, improvements after, preserving natural metric order within each group.
        return Verdict.Compared(event, beforeDays.size, afterDays.size, deltas.sortedBy { !it.worse }, steady)
    }

    private fun DayMetrics.value(metric: Metric): Double? = when (metric) {
        Metric.SCREEN_POWER -> screenOnMw
        Metric.SCREEN_OFF_DRAIN -> screenOffPercentPerHour
        Metric.NIGHT_DRAIN -> nightDrainPerHour
        Metric.NIGHT_DEEP_SLEEP -> nightDeepShare
        Metric.HEAT_THROTTLE -> throttledMinutes
    }

    /** The change from [before] to [after] when it is clear, else null. Deep sleep is a share: only its absolute change counts. */
    private fun delta(metric: Metric, before: Double, after: Double): Delta? {
        val (minRel, minAbs) = when (metric) {
            Metric.SCREEN_POWER -> SCREEN_POWER_REL to SCREEN_POWER_ABS
            Metric.SCREEN_OFF_DRAIN, Metric.NIGHT_DRAIN -> DRAIN_REL to DRAIN_ABS
            Metric.NIGHT_DEEP_SLEEP -> 0.0 to NIGHT_DEEP_ABS
            Metric.HEAT_THROTTLE -> HEAT_REL to HEAT_ABS
        }
        val diff = abs(after - before)
        if (diff < minAbs - EPS) return null
        if (before > 0.0 && diff / before < minRel - EPS) return null
        val up = after > before
        return Delta(metric, before, after, worse = if (metric == Metric.NIGHT_DEEP_SLEEP) !up else up)
    }
}

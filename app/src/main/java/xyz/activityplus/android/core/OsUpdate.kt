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
        val throttledMinutes: Double = 0.0,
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

        /** Enough days on both sides; empty [deltas] means no clear change since the update. */
        data class Compared(
            override val event: Event,
            val beforeDays: Int,
            val afterDays: Int,
            val deltas: List<Delta>,
        ) : Verdict
    }

    /** Days before the update that form the baseline, and the most days after it. The update day itself is mixed and excluded. */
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

    fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        if (sorted.isEmpty()) return 0.0
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /**
     * Compares medians of [days] over up to [BEFORE_DAYS] days before the update
     * (`updateDay - 7..updateDay - 1`) against up to [AFTER_DAYS] complete days after
     * (`updateDay + 1..min(today - 1, updateDay + 14)`), excluding the mixed update day itself.
     */
    fun compare(event: Event, days: Map<String, DayMetrics>, today: LocalDate, zone: ZoneId): Verdict {
        val updateDay = Instant.ofEpochMilli(event.timeMillis).atZone(zone).toLocalDate()
        val daysSince = ChronoUnit.DAYS.between(updateDay, today).toInt().coerceAtLeast(0)
        if (daysSince < SETTLE_DAYS) return Verdict.Settling(event, daysSince)

        val beforeKeys = (BEFORE_DAYS downTo 1).map { updateDay.minusDays(it.toLong()).toString() }
        val beforeDays = beforeKeys.mapNotNull { days[it] }
        if (beforeDays.size < MIN_BEFORE_DAYS) return Verdict.TooLittleBefore(event, beforeDays.size)

        val lastAfter = minOf(today.minusDays(1), updateDay.plusDays(AFTER_DAYS.toLong()))
        val afterKeys = generateSequence(updateDay.plusDays(1)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastAfter) }
            .map { it.toString() }
            .toList()
        val afterDays = afterKeys.mapNotNull { days[it] }
        if (afterDays.size < MIN_AFTER_DAYS) return Verdict.Settling(event, daysSince)

        val deltas = ArrayList<Delta>()
        compareRelative(
            metric = Metric.SCREEN_POWER,
            before = beforeDays.mapNotNull { it.screenOnMw },
            after = afterDays.mapNotNull { it.screenOnMw },
            minRel = SCREEN_POWER_REL,
            minAbs = SCREEN_POWER_ABS,
            higherIsWorse = true,
        )?.let { deltas += it }

        compareRelative(
            metric = Metric.SCREEN_OFF_DRAIN,
            before = beforeDays.mapNotNull { it.screenOffPercentPerHour },
            after = afterDays.mapNotNull { it.screenOffPercentPerHour },
            minRel = DRAIN_REL,
            minAbs = DRAIN_ABS,
            higherIsWorse = true,
        )?.let { deltas += it }

        compareRelative(
            metric = Metric.NIGHT_DRAIN,
            before = beforeDays.mapNotNull { it.nightDrainPerHour },
            after = afterDays.mapNotNull { it.nightDrainPerHour },
            minRel = DRAIN_REL,
            minAbs = DRAIN_ABS,
            higherIsWorse = true,
        )?.let { deltas += it }

        compareAbsolute(
            metric = Metric.NIGHT_DEEP_SLEEP,
            before = beforeDays.mapNotNull { it.nightDeepShare },
            after = afterDays.mapNotNull { it.nightDeepShare },
            minAbs = NIGHT_DEEP_ABS,
            higherIsWorse = false,
        )?.let { deltas += it }

        compareRelative(
            metric = Metric.HEAT_THROTTLE,
            before = beforeDays.map { it.throttledMinutes },
            after = afterDays.map { it.throttledMinutes },
            minRel = HEAT_REL,
            minAbs = HEAT_ABS,
            higherIsWorse = true,
        )?.let { deltas += it }

        // Regressions first, improvements after, preserving natural metric order within each group.
        val ordered = deltas.sortedBy { !it.worse }
        return Verdict.Compared(event, beforeDays.size, afterDays.size, ordered)
    }

    private fun compareRelative(
        metric: Metric,
        before: List<Double>,
        after: List<Double>,
        minRel: Double,
        minAbs: Double,
        higherIsWorse: Boolean,
    ): Delta? {
        if (before.size < MIN_BEFORE_DAYS || after.size < MIN_AFTER_DAYS) return null
        val b = median(before)
        val a = median(after)
        val diff = abs(a - b)
        if (diff < minAbs - EPS) return null
        if (b > 0.0 && diff / b < minRel - EPS) return null
        val worse = if (higherIsWorse) a > b else a < b
        return Delta(metric, b, a, worse)
    }

    private fun compareAbsolute(
        metric: Metric,
        before: List<Double>,
        after: List<Double>,
        minAbs: Double,
        higherIsWorse: Boolean,
    ): Delta? {
        if (before.size < MIN_BEFORE_DAYS || after.size < MIN_AFTER_DAYS) return null
        val b = median(before)
        val a = median(after)
        if (abs(a - b) < minAbs - EPS) return null
        val worse = if (higherIsWorse) a > b else a < b
        return Delta(metric, b, a, worse)
    }
}

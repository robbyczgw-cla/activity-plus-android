package xyz.activityplus.android.data

import android.content.Context
import xyz.activityplus.android.core.Unusual
import java.time.LocalDate

/**
 * What a normal day looks like per app, for data and time on screen, from the days [UpdateLog] keeps.
 * The Overview asks every minute and finished days do not change, so the answer is kept for a while.
 * Blocking: call off the main thread.
 */
object UsageBaseline {
    data class Baseline(val data: Map<String, Unusual.Usual>, val screen: Map<String, Unusual.Usual>)

    private val NONE = Baseline(emptyMap(), emptyMap())
    private const val KEEP_MS = 10 * 60_000L

    private class Kept(val day: LocalDate, val at: Long, val baseline: Baseline)

    @Volatile private var kept: Kept? = null

    /** After "Delete history" or an import. */
    fun forget() { kept = null }

    fun load(context: Context, today: LocalDate, now: Long = System.currentTimeMillis()): Baseline {
        kept?.takeIf { it.day == today && now - it.at in 0 until KEEP_MS }?.let { return it.baseline }
        val log = UpdateLog.ifExists(context) ?: return NONE
        val from = today.minusDays(Unusual.WINDOW_DAYS.toLong()).toString()
        val to = today.minusDays(1).toString()
        val data = log.netByDay(from, to).mapValues { (_, days) -> days.mapValues { (it.value.first + it.value.second).toDouble() } }
        val screen = log.screenByDay(from, to).mapValues { (_, days) -> days.mapValues { it.value.toDouble() } }
        val baseline = Baseline(Unusual.usual(data, log.netDays(from, to)), Unusual.usual(screen, log.screenDays(from, to)))
        kept = Kept(today, now, baseline)
        return baseline
    }
}

package xyz.activityplus.android.core

/**
 * "Unusual today" for data and time on screen. Today counts only when it is several times a normal day
 * and above every measured day before: a podcast app that downloads each Sunday is not news, an app that
 * suddenly sends a gigabyte is. Today is compared while it is still running, so a hit can only grow.
 */
object Unusual {
    /** Finished days an app needs from its first use on; before that nobody knows what is normal for it. */
    const val MIN_DAYS = 5

    /** How many finished days are looked at, at most. */
    const val WINDOW_DAYS = 14

    private const val DATA_MIN_BYTES = 300_000_000.0
    private const val DATA_FACTOR = 3.0
    private const val SCREEN_MIN_SECONDS = 3_600.0
    private const val SCREEN_FACTOR = 2.5

    /** Below these a factor would be absurd ("900×"), so the text says "almost nothing" instead. */
    private const val DATA_CRUMBS = 5_000_000.0
    private const val SCREEN_CRUMBS = 300.0

    /** An app's finished days: the median, the highest one, and how many there are. */
    data class Usual(val median: Double, val max: Double, val days: Int)

    /** [factor] is null when a normal day is next to nothing. */
    data class Hit(val today: Double, val usual: Usual, val factor: Double?)

    /**
     * What is normal per app, from [byDay] (app to day to value) over the days in [measured]. A measured day
     * without a row counts as zero, but only from the app's first row on: before that it was not installed,
     * or not used yet.
     */
    fun usual(byDay: Map<String, Map<String, Double>>, measured: Set<String>): Map<String, Usual> {
        val out = HashMap<String, Usual>()
        for ((pkg, days) in byDay) {
            val first = days.keys.filter { it in measured }.minOrNull() ?: continue
            val values = measured.filter { it >= first }.map { days[it] ?: 0.0 }
            if (values.size < MIN_DAYS) continue
            out[pkg] = Usual(SinceUpdate.median(values), values.max(), values.size)
        }
        return out
    }

    fun data(todayBytes: Long, usual: Usual?): Hit? = hit(todayBytes.toDouble(), usual, DATA_MIN_BYTES, DATA_FACTOR, DATA_CRUMBS)

    fun screen(todaySeconds: Long, usual: Usual?): Hit? = hit(todaySeconds.toDouble(), usual, SCREEN_MIN_SECONDS, SCREEN_FACTOR, SCREEN_CRUMBS)

    private fun hit(today: Double, usual: Usual?, min: Double, factor: Double, crumbs: Double): Hit? {
        if (usual == null || today < min || today <= usual.max || today < usual.median * factor) return null
        return Hit(today, usual, if (usual.median >= crumbs) today / usual.median else null)
    }
}

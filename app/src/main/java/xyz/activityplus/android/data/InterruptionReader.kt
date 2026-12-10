package xyz.activityplus.android.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.ForegroundTracker
import xyz.activityplus.android.core.Interrupters

/**
 * The notification interruptions of the last seven days (today included), for the places that do not
 * read the usage events anyway: the self-test, the "nothing today" check of the Apps card and other
 * features. The Apps screen and the diagnosis count them in their own pass ([xyz.activityplus.android.core.AppUsageReader]).
 */
object InterruptionReader {
    const val DAYS = 7

    /** Results stay this long, so a screen that asks per app does not read the week again each time. */
    private const val KEEP_MS = 60_000L

    @Volatile private var last: Pair<Long, Interrupters.Tally>? = null

    /** One bounded pass over the week's usage events; null without usage access. Runs off the main thread. */
    fun week(context: Context, now: Long = System.currentTimeMillis()): Interrupters.Tally? {
        if (!ForegroundTracker.hasUsageAccess(context)) return null
        last?.let { (time, tally) -> if (now - time in 0 until KEEP_MS) return tally }
        return scan(context, now, null, excludePackage = context.packageName).also { last = now to it }
    }

    /**
     * For the self-test: the week, plus how many events of each type the phone delivered. A phone with
     * screen events (15, 16) but no type 12 leaves the interruptions out; one with neither reports little at all.
     */
    fun selfTest(context: Context, now: Long = System.currentTimeMillis()): Pair<Interrupters.Tally, Map<Int, Int>> {
        val types = HashMap<Int, Int>()
        return scan(context, now, types, excludePackage = null) to types.toSortedMap()
    }

    private fun scan(context: Context, now: Long, types: MutableMap<Int, Int>?, excludePackage: String?): Interrupters.Tally {
        val from = ActivityPlusApp.startOfDay(now) - (DAYS - 1) * 86_400_000L
        val counter = Interrupters.Counter(from, ActivityPlusApp::dayKey, excludePackage = excludePackage)
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return counter.result()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            counter.add(e.eventType, e.packageName, e.timeStamp)
            if (types != null) types[e.eventType] = (types[e.eventType] ?: 0) + 1
        }
        return counter.result()
    }

    /**
     * Per package, how often its notifications made a sound, vibrated or popped up in the last seven days
     * (today included) and how often the screen came on right after. Packages without any are missing; the
     * map is empty without usage access or on a phone that does not report these events. Runs off the main
     * thread; one pass for all apps, kept for a minute.
     */
    fun weekCounts(context: Context): Map<String, Interrupters.Count> =
        week(context)?.total()?.associateBy { it.pkg }.orEmpty()
}

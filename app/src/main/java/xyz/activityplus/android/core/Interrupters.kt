package xyz.activityplus.android.core

/**
 * "Who interrupts you": per app and day, the notifications that made a sound, vibrated or popped up,
 * and how often the screen came on right after one of them. Read from the usage events Android keeps
 * anyway; no notification access, never any notification content. (Not to be confused with
 * [Interruptions], which counts Android stopping Activity+ itself.)
 *
 * What this relies on, from the AOSP sources of Android 10 to 16 (API 29–36):
 * - NotificationManagerService reports an interruptive notification to UsageStatsService once per
 *   posted notification record (maybeRecordInterruptionLocked: "isInterruptive() &&
 *   !hasRecordedInterruption()"). A notification is interruptive when it made a sound or vibrated, or
 *   when it is new or visibly changed (isVisuallyInterruptive; group summaries never count). That is
 *   the event type 12, NOTIFICATION_INTERRUPTION, @hide in UsageEvents.Event, hence the number here.
 *   Android's own notification settings count the same events for "about N notifications per week".
 * - Callers without MANAGE_NOTIFICATIONS get the event with the channel id replaced by a placeholder
 *   (UsageEvents OBFUSCATE_NOTIFICATION_EVENTS, Android 11+); the package stays. We never read the channel.
 * - SCREEN_INTERACTIVE (15) and SCREEN_NON_INTERACTIVE (16) are public since API 28.
 * - Events arrive in time order. Phone makers may leave type 12 out entirely; see [State.NOT_REPORTED].
 */
object Interrupters {
    /** UsageEvents.Event.NOTIFICATION_INTERRUPTION, hidden from the SDK. */
    const val NOTIFICATION_INTERRUPTION = 12

    /** UsageEvents.Event.ACTIVITY_RESUMED: someone used the phone that day. */
    const val ACTIVITY_RESUMED = 1
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16

    /**
     * A screen that comes on this soon after a notification arrived on a dark screen counts as "turned the
     * screen on". A phone that lights up for a notification does so within a second; a person who reaches
     * for the phone after a buzz takes a few seconds. Much later, the pick-up is more likely unrelated.
     */
    const val SCREEN_ON_WINDOW_MS = 10_000L

    /**
     * A day with this many interruptions from one app is a diagnosis finding. People get about 60
     * notifications a day from all apps together (Pielot et al., MobileHCI 2014: 63.5 on average); 50 from
     * a single app is a whole day's worth from one source, every 20 minutes over 16 waking hours. Busy chat
     * groups reach it, and that is worth knowing: their sound can be turned off per channel.
     */
    const val NOISY_PER_DAY = 50

    /**
     * Days of use without a single interruption before we say the phone may not report them. A phone in
     * use gets interruptive notifications every day (a new message, an update, a reminder); three silent
     * days of use are far more likely a phone that leaves the event out than a truly quiet week.
     */
    const val SILENT_DAYS = 3

    /** Interruptions of one app; [screenOn] of them were followed by the screen coming on. */
    data class Count(val pkg: String, val times: Int, val screenOn: Int)

    /** The counts per day (a day key, e.g. "2026-12-03") and package for one range of days. */
    class Tally(
        val byDay: Map<String, Map<String, Count>>,
        /** Interruption events in the range, all apps. */
        val events: Int,
        /** Days in the range on which the screen came on or an app was opened. */
        val usedDays: Int,
    ) {
        /** Per app over the whole range, the most interruptions first. */
        fun total(): List<Count> = byDay.values.flatMap { it.values }.groupBy { it.pkg }
            .map { (pkg, c) -> Count(pkg, c.sumOf { it.times }, c.sumOf { it.screenOn }) }
            .sortedWith(ORDER)

        /** Per app on one day, the most interruptions first; empty for a day without any. */
        fun on(day: String): List<Count> = byDay[day].orEmpty().values.sortedWith(ORDER)

        companion object {
            val EMPTY = Tally(emptyMap(), 0, 0)
        }
    }

    private val ORDER = compareByDescending<Count> { it.times }.thenByDescending { it.screenOn }.thenBy { it.pkg }

    /**
     * Fed with the usage events in time order, one by one, so it can ride along a pass that reads them
     * for something else. Counts what happened at or after [from]; earlier events only tell whether the
     * screen was on. [dayOf] turns a time into the day key.
     */
    class Counter(
        private val from: Long,
        private val dayOf: (Long) -> String,
        private val excludePackage: String? = null,
    ) {
        private val counts = HashMap<String, HashMap<String, IntArray>>()
        private val usedDays = HashSet<String>()
        private var events = 0
        /** Null until the first screen event: then we do not know whether it was on. */
        private var screenOn: Boolean? = null
        private var pendingPkg: String? = null
        private var pendingTime = 0L

        fun add(type: Int, pkg: String?, time: Long) {
            when (type) {
                NOTIFICATION_INTERRUPTION -> {
                    if (pkg == null) return
                    if (time >= from) events++
                    // The own package's ongoing status bar notification still proves the phone reports
                    // type 12 events, but must not show up as an interrupting app.
                    if (pkg == excludePackage) return
                    if (time >= from) bump(time, pkg)[0]++
                    // The latest one before the screen comes on gets the credit.
                    if (screenOn != true) {
                        pendingPkg = pkg
                        pendingTime = time
                    }
                }
                SCREEN_INTERACTIVE -> {
                    val p = pendingPkg
                    // A screen coming on was off before, also when we saw no event saying so.
                    if (p != null && screenOn != true && pendingTime >= from && time - pendingTime in 0..SCREEN_ON_WINDOW_MS) {
                        bump(pendingTime, p)[1]++
                    }
                    pendingPkg = null
                    screenOn = true
                    if (time >= from) usedDays += dayOf(time)
                }
                SCREEN_NON_INTERACTIVE -> {
                    screenOn = false
                    pendingPkg = null
                }
                ACTIVITY_RESUMED -> if (time >= from) usedDays += dayOf(time)
            }
        }

        private fun bump(time: Long, pkg: String) = counts.getOrPut(dayOf(time)) { HashMap() }.getOrPut(pkg) { IntArray(2) }

        fun result() = Tally(
            counts.mapValues { (_, apps) -> apps.mapValues { (pkg, n) -> Count(pkg, n[0], n[1]) } },
            events,
            usedDays.size,
        )
    }

    /** Convenience for a finished list of events: (type, package, time) in time order. */
    fun tally(events: List<Triple<Int, String?, Long>>, from: Long, dayOf: (Long) -> String): Tally =
        Counter(from, dayOf).apply { events.forEach { (type, pkg, time) -> add(type, pkg, time) } }.result()

    enum class State {
        /** Apps to list. */
        SOME,

        /** None in the range, but the phone does report them (there were some in the week). */
        NONE,

        /** None for days of use: this phone may well not report them, so we cannot claim silence. */
        NOT_REPORTED,

        /** None yet and too few days of use to tell whether the phone reports them. */
        TOO_EARLY,
    }

    /** What a list of [rows] for a range may honestly say, given the [week] around it. */
    fun state(rows: List<Count>, week: Tally): State = when {
        rows.isNotEmpty() -> State.SOME
        week.events > 0 -> State.NONE
        week.usedDays >= SILENT_DAYS -> State.NOT_REPORTED
        else -> State.TOO_EARLY
    }

    /** The apps that interrupted at least [NOISY_PER_DAY] times on one day, the most first. */
    fun noisy(day: List<Count>): List<Count> = day.filter { it.times >= NOISY_PER_DAY }.sortedWith(ORDER)
}

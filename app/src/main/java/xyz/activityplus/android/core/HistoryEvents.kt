package xyz.activityplus.android.core

/**
 * What happened while the history chart's curve was drawn: app updates, heat throttling, crashes
 * and freezes of apps, and the changes the user marked with "I did this". Each store keeps its own
 * rows; this puts them on one time line and groups them into markers that stay apart at the chart's
 * width, so a bend in the curve can be read next to what came right before it. Pure, so the screen
 * and the tests share it.
 */
object HistoryEvents {
    /** In the order of importance: a marker with several kinds takes the shape of the first. */
    enum class Kind { CRASH, HEAT, UPDATE, ACTION }

    sealed interface Event {
        val time: Long
        val pkg: String?
        val kind: Kind
    }

    data class Update(override val time: Long, override val pkg: String, val versionName: String?) : Event {
        override val kind get() = Kind.UPDATE
    }

    /** An Android version, security patch, system build or Play System update. */
    data class SystemUpdate(override val time: Long, val update: OsUpdate.Event) : Event {
        override val pkg: String? = null
        override val kind get() = Kind.UPDATE
    }

    /** A throttling stretch, at its start; [pkg] is the app on screen then. */
    data class Heat(override val time: Long, override val pkg: String?, val durationMillis: Long, val ongoing: Boolean) : Event {
        override val kind get() = Kind.HEAT
    }

    /** [reason] is Android's exit reason (ApplicationExitInfo), one of the problem kinds of [ExitLog.classify]. */
    data class Crash(override val time: Long, override val pkg: String, val reason: Int) : Event {
        override val kind get() = Kind.CRASH
    }

    /** "I did this"; [pkg] null is a change for the whole phone. [finding] is the finding's kind. */
    data class Action(override val time: Long, override val pkg: String?, val finding: String) : Event {
        override val kind get() = Kind.ACTION
    }

    /**
     * The events in [from]..[to], oldest first. [thermal] are the thermal store's status changes from
     * [from] on (oldest first); a stretch that began before [from] is left out, its start is not in
     * the range. Exits other than crashes and freezes are Android's normal work, not events.
     */
    fun collect(
        from: Long,
        to: Long,
        updates: List<UpdateDetect.Event>,
        thermal: List<Thermal.Event>,
        exits: List<ExitLog.Exit>,
        actions: List<Action>,
        osUpdates: List<OsUpdate.Event> = emptyList(),
    ): List<Event> {
        val out = ArrayList<Event>()
        updates.forEach { out += Update(it.timeMillis, it.pkg, it.newName) }
        osUpdates.forEach { out += SystemUpdate(it.timeMillis, it) }
        Thermal.episodes(thermal, to).forEach { out += Heat(it.startMillis, it.pkg, it.durationMillis, it.ongoing) }
        exits.filter { ExitLog.classify(it) == ExitLog.Category.PROBLEM }.forEach { out += Crash(it.timestamp, it.pkg, it.reason) }
        out += actions
        return out.filter { it.time in from..to }.sortedWith(compareBy<Event> { it.time }.thenBy { it.kind })
    }

    /** As many points as the chart has: one a minute, between 2 and 160. */
    fun bucketCount(from: Long, to: Long): Int = ((to - from) / 60_000).toInt().coerceIn(2, 160)

    /** The chart's point [time] falls into; the same maths the chart uses to average its samples. */
    fun bucketOf(time: Long, from: Long, to: Long, count: Int): Int {
        val width = (to - from).toDouble() / count
        return ((time - from) / width).toInt().coerceIn(0, count - 1)
    }

    /**
     * One marker on the chart: the points [first]..[last] and the events in them, oldest first. A
     * marker is [span] points wide, so two never overlap however many events there are.
     */
    data class Marker(val first: Int, val last: Int, val events: List<Event>) {
        /** The most important kind in it, for its shape. */
        val kind: Kind get() = events.minOf { it.kind }
        val center: Double get() = (first + last) / 2.0
        operator fun contains(point: Int) = point in first..last
    }

    /**
     * Groups [events] (oldest first) into markers on a chart of [count] points over [from]..[to].
     * [span] is how many points one marker covers at the chart's width. A marker starts at its first
     * event; the ones that follow within [span] points join it. Events outside the chart are left out.
     */
    fun markers(events: List<Event>, from: Long, to: Long, count: Int, span: Int): List<Marker> {
        val width = span.coerceAtLeast(1)
        val out = ArrayList<Marker>()
        var first = -1
        var group = ArrayList<Event>()
        fun close() {
            if (group.isNotEmpty()) out += Marker(first, minOf(first + width - 1, count - 1), group)
            group = ArrayList()
        }
        for (e in events) {
            if (e.time < from || e.time > to) continue
            val point = bucketOf(e.time, from, to, count)
            if (group.isEmpty() || point > first + width - 1) {
                close()
                first = point
            }
            group += e
        }
        close()
        return out
    }

    /** The marker that covers [point], if any. */
    fun at(markers: List<Marker>, point: Int?): Marker? = point?.let { p -> markers.firstOrNull { p in it } }

    /** The first point of the next marker after [point] (or of the first one), for stepping from event to event. */
    fun next(markers: List<Marker>, point: Int?): Int? = markers.firstOrNull { point == null || it.first > point }?.first

    /** The first point of the marker before the one at [point] (or of the last one). */
    fun previous(markers: List<Marker>, point: Int?): Int? = markers.lastOrNull { point == null || it.last < point }?.first
}

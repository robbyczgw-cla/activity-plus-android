package xyz.activityplus.android.core

/**
 * The app report card: one mark per category, A to F, for one app compared with the user's own other
 * apps over the last 7 days. Pure, so the scale, the floors and the corner cases are unit-tested.
 *
 * How a mark comes about, per measure:
 * - At or below the measure's [Measure.floor] the mark is A, whatever the other apps do: a few kB of
 *   data or one wakeup is no problem, even on a phone where every other app does less.
 * - Otherwise the share of the other apps with a value strictly below this one decides (ties count in the
 *   app's favour: it is only marked worse than apps it really exceeds). A below 50 %, B to 75 %, C to 90 %,
 *   D to 97 %, F from 97 %: the top 3 %, the few apps that really stand out on this phone.
 * - Fewer than [MIN_OTHERS] other apps with data: no mark, a comparison with two apps says nothing.
 * - F needs at least [MIN_OTHERS_FOR_F] other apps; with fewer the highest app gets D at most, since "the
 *   top 3 %" of a dozen apps is just whichever app was highest this week.
 * A category with two measures (wakeups and wakelock time, storage size and growth) gets the worse mark.
 * The overall mark is the worst category's, and names the categories that set it.
 */
object AppReport {
    enum class Grade { A, B, C, D, F }

    /** What is measured, with the floor in the measure's unit. */
    enum class Measure(val floor: Double) {
        /** Average power while the app was on screen, mW. Per hour, so long use alone is no bad mark. */
        SCREEN_POWER(1_000.0),
        /** Background battery per measured day, mAh (Android's estimate, BackgroundStore). */
        BACKGROUND_MAH(5.0),
        /** Wakeups per measured day. One an hour is normal for a messenger. */
        WAKEUPS(24.0),
        /** Wakelock seconds per measured day. */
        WAKELOCK(300.0),
        /** Mobile and Wi-Fi bytes while not on screen, per day. */
        BACKGROUND_BYTES(2_000_000.0),
        /** App and data without the cache, bytes. */
        STORAGE_SIZE(200_000_000.0),
        /** Growth of app and data over about the week, bytes; shrinking is below the floor. */
        STORAGE_GROWTH(50_000_000.0),
        /** Crashes and freezes (ExitLog.Category.PROBLEM) in the 7 days. One is no pattern. */
        PROBLEM_EXITS(1.0),
        /** Uses of location, camera or microphone in the background in the 7 days. */
        SENSOR_BACKGROUND(2.0),
        /** Notifications that interrupted, per day. Source not wired yet, see Category.INTERRUPTIONS. */
        INTERRUPTIONS(5.0),
    }

    /** In the order the card shows them. */
    enum class Category(val measures: List<Measure>) {
        SCREEN_BATTERY(listOf(Measure.SCREEN_POWER)),
        BACKGROUND_BATTERY(listOf(Measure.BACKGROUND_MAH)),
        WAKEUPS(listOf(Measure.WAKEUPS, Measure.WAKELOCK)),
        BACKGROUND_DATA(listOf(Measure.BACKGROUND_BYTES)),
        STORAGE(listOf(Measure.STORAGE_SIZE, Measure.STORAGE_GROWTH)),
        CRASHES(listOf(Measure.PROBLEM_EXITS)),
        SENSORS(listOf(Measure.SENSOR_BACKGROUND)),
        /**
         * Interrupting notifications. INTEGRATOR: the source is built elsewhere; until the loader gives
         * Measure.INTERRUPTIONS an Input, it is [Missing.NOT_CONNECTED] and the card leaves it out.
         */
        INTERRUPTIONS(listOf(Measure.INTERRUPTIONS)),
    }

    /** Why there is no mark. */
    enum class Missing {
        /** Usage access is off: nothing about other apps is visible. */
        NO_USAGE_ACCESS,
        /** Needs a grant on the pro page (computer grant or the battery counters). */
        NEEDS_GRANT,
        /** Has the grant, but the automatic measurement is switched off. */
        TURNED_OFF,
        /** Android 10 has no exit records. */
        NOT_SUPPORTED,
        /** Allowed, but nothing stored yet: the service collects it while it runs. */
        NOT_RECORDED_YET,
        /** Fewer than [MIN_DAYS] days recorded; the count says how many. */
        TOO_FEW_DAYS,
        /** On screen too briefly while measured for a fair per-hour figure. */
        TOO_LITTLE_USE,
        /** Installed within the window: no size a week ago to grow from. */
        NEW_APP,
        /** Fewer than [MIN_OTHERS] other apps with data; the count says how many. */
        TOO_FEW_APPS,
        /** The category's source is not wired into this build. */
        NOT_CONNECTED,
    }

    sealed interface Input {
        /**
         * Values per package. [absentIsZero]: an app without a row did nothing (counters that cover every
         * app); otherwise it was not measured, and [absent] says why.
         */
        data class Values(
            val byApp: Map<String, Double>,
            val absentIsZero: Boolean,
            val absent: Missing = Missing.NOT_RECORDED_YET,
        ) : Input

        /** [count] goes with [Missing.TOO_FEW_DAYS]: the days there are. */
        data class Unavailable(val reason: Missing, val count: Int = 0) : Input
    }

    /** One measure's mark. [share] is the part of the [others] apps with a lower value, 0..1. */
    data class Mark(
        val measure: Measure,
        val grade: Grade,
        val value: Double,
        val share: Double,
        val others: Int,
        /** At or below the floor: A without looking at the others. */
        val low: Boolean,
    )

    /** A category: a [mark], or why there is none ([missing], with its [count]). */
    data class Result(val category: Category, val mark: Mark?, val missing: Missing?, val count: Int = 0)

    data class Card(
        val results: List<Result>,
        /** Null when no category has a mark. */
        val overall: Grade?,
        /** The categories with the overall mark, in card order; empty without one. */
        val weakest: List<Category>,
    ) {
        val graded get() = results.count { it.mark != null }
        /** Categories a user can see: the ones whose source exists in this build. */
        val shown get() = results.filter { it.missing != Missing.NOT_CONNECTED }
    }

    const val MIN_OTHERS = 4
    const val MIN_OTHERS_FOR_F = 20
    const val MIN_DAYS = 3
    const val DAYS = 7

    /** The scale on the share of other apps below: A under the median, F in the top 3 %. */
    fun gradeFor(share: Double, others: Int): Grade {
        val g = when {
            share < 0.50 -> Grade.A
            share < 0.75 -> Grade.B
            share < 0.90 -> Grade.C
            share < 0.97 -> Grade.D
            else -> Grade.F
        }
        return if (g == Grade.F && others < MIN_OTHERS_FOR_F) Grade.D else g
    }

    /**
     * One measure for [pkg]. Only packages in [population] (the user's apps) count as others; the app itself
     * is never its own competition. Rows whose package starts with "#" are no apps.
     */
    fun mark(pkg: String, measure: Measure, input: Input?, population: Set<String>): Result {
        val category = Category.entries.first { measure in it.measures }
        val values = when (input) {
            null -> return Result(category, null, Missing.NOT_CONNECTED)
            is Input.Unavailable -> return Result(category, null, input.reason, input.count)
            is Input.Values -> input
        }
        val value = values.byApp[pkg] ?: if (values.absentIsZero) 0.0 else return Result(category, null, values.absent)
        val others = values.byApp.filterKeys { it != pkg && it in population && !it.startsWith("#") }.values
        if (value <= measure.floor) return Result(category, Mark(measure, Grade.A, value, 0.0, others.size, low = true), null)
        if (others.size < MIN_OTHERS) return Result(category, null, Missing.TOO_FEW_APPS, others.size)
        val share = others.count { it < value }.toDouble() / others.size
        return Result(category, Mark(measure, gradeFor(share, others.size), value, share, others.size, low = false), null)
    }

    /** A category: the worse of its measures' marks; the first measure's reason when none has a mark. */
    fun category(pkg: String, category: Category, inputs: Map<Measure, Input>, population: Set<String>): Result {
        val results = category.measures.map { mark(pkg, it, inputs[it], population) }
        // maxBy keeps the first of equal marks: the category's main measure explains it.
        return results.filter { it.mark != null }.maxByOrNull { it.mark!!.grade.ordinal } ?: results.first()
    }

    fun card(pkg: String, inputs: Map<Measure, Input>, population: Set<String>): Card {
        val results = Category.entries.map { category(pkg, it, inputs, population) }
        val overall = results.mapNotNull { it.mark?.grade }.maxByOrNull { it.ordinal }
        val weakest = if (overall == null) emptyList() else results.filter { it.mark?.grade == overall }.map { it.category }
        return Card(results, overall, weakest)
    }

    /** Every wired source unavailable for the same [reason], e.g. no usage access. */
    fun unavailable(reason: Missing): Map<Measure, Input> =
        Measure.entries.filter { it != Measure.INTERRUPTIONS }.associateWith { Input.Unavailable(reason) }

    /** "more than 93 %": rounded down, so 99.6 % never reads as "more than 100 %". */
    fun percentBelow(share: Double): Int = kotlin.math.floor(share * 100 + 1e-9).toInt().coerceIn(0, 100)
}

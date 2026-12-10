package xyz.activityplus.android.ui

import android.content.Context
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppReport
import xyz.activityplus.android.core.AppReport.Category
import xyz.activityplus.android.core.AppReport.Mark
import xyz.activityplus.android.core.AppReport.Measure
import xyz.activityplus.android.core.AppReport.Missing
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.ShareReport
import xyz.activityplus.android.core.UsageCost
import xyz.activityplus.android.pro.AppOpsParser.Sensor
import xyz.activityplus.android.share.ReportBuilder
import xyz.activityplus.android.share.ReportCardImage
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the wording of one app's card needs beyond the marks. */
data class AppReportExtras(
    /** mWh of a full battery; without it the on-screen cost reads in watts. */
    val batteryMwh: Double? = null,
    val growthDays: Double? = null,
    /** The sensors this app used in the background, in the order that matters to a person. */
    val sensors: List<Sensor> = emptyList(),
)

/** The report card in words, for the sheet and for sharing; the same lines in both. */
object AppReportText {
    fun name(c: Context, category: Category): String = c.getString(
        when (category) {
            Category.SCREEN_BATTERY -> R.string.ar_cat_screen
            Category.BACKGROUND_BATTERY -> R.string.ar_cat_background
            Category.WAKEUPS -> R.string.ar_cat_wakeups
            Category.BACKGROUND_DATA -> R.string.ar_cat_data
            Category.STORAGE -> R.string.ar_cat_storage
            Category.CRASHES -> R.string.ar_cat_crashes
            Category.SENSORS -> R.string.ar_cat_sensors
            Category.INTERRUPTIONS -> R.string.ar_cat_interruptions
        },
    )

    /** "42 wakeups a day · more than 93 % of your apps", or why there is no mark. */
    fun line(c: Context, result: AppReport.Result, extras: AppReportExtras): String {
        val mark = result.mark ?: return missing(c, result)
        return value(c, mark, extras) + " · " + compare(c, mark)
    }

    fun value(c: Context, m: Mark, x: AppReportExtras): String {
        val res = c.resources
        val days = AppReport.DAYS
        return when (m.measure) {
            Measure.SCREEN_POWER -> c.getString(
                R.string.ar_v_screen,
                x.batteryMwh?.let { Format.number(m.value / it * 100, 1) + " %" } ?: Format.watts(m.value).toString(),
            )
            Measure.BACKGROUND_MAH -> c.getString(R.string.ar_v_background, Format.number(m.value, if (m.value < 10) 1 else 0) + " mAh")
            Measure.WAKEUPS -> m.value.roundToInt().let { res.getQuantityString(R.plurals.ar_v_wakeups, it, it) }
            Measure.WAKELOCK -> c.getString(R.string.ar_v_wakelock, Format.duration(m.value.roundToLong()))
            Measure.BACKGROUND_BYTES -> c.getString(R.string.ar_v_data, Format.bytes(m.value.roundToLong()).toString())
            Measure.STORAGE_SIZE -> c.getString(R.string.ar_v_size, Format.bytes(m.value.roundToLong()).toString())
            Measure.STORAGE_GROWTH -> {
                val d = (x.growthDays ?: days.toDouble()).roundToInt().coerceAtLeast(1)
                res.getQuantityString(R.plurals.ar_v_growth, d, Format.bytes(m.value.roundToLong().coerceAtLeast(0)).toString(), d)
            }
            Measure.PROBLEM_EXITS -> m.value.roundToInt().let {
                if (it == 0) c.getString(R.string.ar_v_crashes_none, days) else res.getQuantityString(R.plurals.ar_v_crashes, it, it, days)
            }
            Measure.SENSOR_BACKGROUND -> m.value.roundToInt().let { n ->
                if (n == 0 || x.sensors.isEmpty()) c.getString(R.string.ar_v_sensors_none, days)
                else res.getQuantityString(R.plurals.ar_v_sensors, n, n, x.sensors.joinToString(", ") { sensor(c, it) }, days)
            }
            Measure.INTERRUPTIONS -> m.value.roundToInt().let { res.getQuantityString(R.plurals.ar_v_interruptions, it, it) }
        }
    }

    fun compare(c: Context, m: Mark): String = when {
        m.low -> c.getString(R.string.ar_low)
        m.share >= 1.0 -> c.getString(R.string.ar_more_than_all)
        AppReport.percentBelow(m.share) == 0 -> c.getString(R.string.ar_not_more)
        else -> c.getString(R.string.ar_more_than, AppReport.percentBelow(m.share))
    }

    fun missing(c: Context, r: AppReport.Result): String = when (r.missing) {
        Missing.NO_USAGE_ACCESS -> c.getString(R.string.ar_m_access)
        Missing.NEEDS_GRANT -> c.getString(R.string.ar_m_grant)
        Missing.TURNED_OFF -> c.getString(R.string.ar_m_off)
        Missing.NOT_SUPPORTED -> c.getString(R.string.ar_m_unsupported)
        Missing.TOO_FEW_DAYS -> c.getString(R.string.ar_m_days, r.count, AppReport.MIN_DAYS)
        Missing.TOO_LITTLE_USE -> c.getString(R.string.ar_m_little_use, (UsageCost.MIN_SECONDS / 60).roundToInt())
        Missing.NEW_APP -> c.getString(R.string.ar_m_new)
        Missing.TOO_FEW_APPS -> c.getString(R.string.ar_m_apps, r.count, AppReport.MIN_OTHERS)
        Missing.NOT_CONNECTED -> c.getString(R.string.ar_m_not_connected)
        Missing.NOT_RECORDED_YET, null -> c.getString(R.string.ar_m_not_yet)
    }

    /** "Set by its weakest category: Wakeups", or why there is no overall mark. */
    fun overall(c: Context, card: AppReport.Card): String {
        if (card.overall == null) return c.getString(R.string.ar_overall_none)
        if (card.overall == AppReport.Grade.A) return c.getString(R.string.ar_overall_even)
        return c.getString(R.string.ar_overall_weakest, card.weakest.joinToString(", ") { name(c, it) })
    }

    /** Only while some shown categories have no mark: how much the overall mark rests on. */
    fun coverage(c: Context, card: AppReport.Card): String? =
        card.shown.size.takeIf { card.overall != null && card.graded < it }?.let { c.getString(R.string.ar_overall_from, card.graded, it) }

    private fun sensor(c: Context, s: Sensor) = c.getString(
        when (s) {
            Sensor.LOCATION -> R.string.sl_location
            Sensor.CAMERA -> R.string.sl_camera
            Sensor.MICROPHONE -> R.string.sl_microphone
            Sensor.BODY -> R.string.sl_body
            Sensor.NEARBY -> R.string.sl_nearby
        },
    )

    /** The app's name as people know it; never the package name, which can say more than the user wants to share. */
    fun shareName(c: Context, pkg: String, label: String): String =
        label.takeIf { it.isNotBlank() && it != pkg } ?: c.getString(R.string.ar_share_unnamed)

    /** The image: name, overall mark, one line per category. */
    fun image(c: Context, name: String, card: AppReport.Card, extras: AppReportExtras): ReportCardImage.Content = ReportCardImage.Content(
        title = name,
        subtitle = c.getString(R.string.ar_caption),
        overall = card.overall,
        overallLabel = c.getString(R.string.ar_overall, card.overall?.name ?: "–"),
        overallDetail = listOfNotNull(overall(c, card), coverage(c, card)).joinToString(" "),
        lines = card.shown.map { ReportCardImage.Line(it.mark?.grade, name(c, it.category), line(c, it, extras)) },
        footer = c.getString(R.string.ar_share_footer),
    )

    /** The text alternative: the same lines as "Wakeups: D · 42 wakeups a day · ...". */
    fun text(c: Context, name: String, card: AppReport.Card, extras: AppReportExtras): ReportBuilder.Report {
        val summary = listOfNotNull(overall(c, card), coverage(c, card)).joinToString(" ")
        val rows = listOf(ShareReport.Row(c.getString(R.string.ar_overall, card.overall?.name ?: "–"), summary)) +
            card.shown.map { r ->
                ShareReport.Row(name(c, r.category), (r.mark?.grade?.name?.let { "$it · " } ?: "") + line(c, r, extras))
            }
        return ReportBuilder.Report(
            title = c.getString(R.string.ar_share_title, name),
            subtitle = c.getString(R.string.ar_caption),
            sections = listOf(ShareReport.Section(c.getString(R.string.ar_share_marks), rows)),
        )
    }
}

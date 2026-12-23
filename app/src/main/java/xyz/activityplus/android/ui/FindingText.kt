package xyz.activityplus.android.ui

import android.content.Context
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Diagnosis
import xyz.activityplus.android.core.Diagnosis.Kind
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.SinceUpdate

/** Turns a [Diagnosis.Finding] into a headline, an explanation and a button label. */
object FindingText {
    data class Text(val title: String, val body: String, val action: String?)

    fun of(c: Context, f: Diagnosis.Finding, fahrenheit: Boolean): Text {
        val v = f.values
        fun bytes(key: String) = Format.bytes((v[key] ?: 0.0).toLong()).toString()
        fun dur(key: String) = Format.duration((v[key] ?: 0.0).toLong())
        val app = f.app ?: ""
        val (title, body) = when (f.kind) {
            Kind.STORAGE_FULL -> c.getString(R.string.f_storage_title) to
                c.getString(R.string.f_storage_body, bytes("free"), bytes("total"))
            Kind.LOW_MEMORY -> c.getString(R.string.f_memory_title) to
                (c.getString(R.string.f_memory_body, bytes("available")) +
                    if (f.app != null) " " + c.getString(R.string.f_on_screen, app) else "")
            Kind.HOT -> c.getString(R.string.f_hot_title) to
                (c.getString(R.string.f_hot_body, Format.temperature(v["temp"] ?: 0.0, fahrenheit).toString()) +
                    if (f.app != null) " " + c.getString(R.string.f_hot_app, app) else "")
            Kind.POWER_SAVE -> c.getString(R.string.f_saver_title) to c.getString(R.string.f_saver_body)
            Kind.TOP_DRAIN_APP -> c.getString(R.string.f_drain_title, app) to
                c.getString(
                    R.string.f_drain_body, Format.energy(v["mwh"] ?: 0.0).toString(), dur("seconds"),
                    Format.percent(v["share"] ?: 0.0),
                )
            Kind.BACKGROUND_SERVICE -> c.getString(R.string.f_service_title, app) to
                c.getString(R.string.f_service_body, dur("seconds"))
            Kind.BACKGROUND_DATA -> c.getString(R.string.f_data_title, app) to
                c.getString(R.string.f_data_body, bytes("bytes"))
            Kind.UNUSUAL_DATA -> c.getString(R.string.f_unusualdata_title, app) to
                unusualData(c, v["bytes"] ?: 0.0, v["mobile"] ?: 0.0, v["usual"] ?: 0.0, (v["days"] ?: 0.0).toInt())
            Kind.WAKELOCK_LIMIT -> c.getString(R.string.f_wakelimit_title, app) to
                c.getString(R.string.f_wakelimit_body, (v["days"] ?: 0.0).toInt(), (v["measured"] ?: 0.0).toInt(), dur("worst"))
            Kind.SINCE_UPDATE -> sinceUpdate(c, f)
            Kind.THROTTLING_APP -> c.getString(R.string.f_throttle_title, app) to
                c.getString(
                    R.string.f_throttle_body, (v["episodes"] ?: 0.0).toInt(), (v["days"] ?: 0.0).toInt(), dur("seconds"),
                    Format.temperature(v["temp"] ?: 0.0, fahrenheit).toString(),
                )
            Kind.BACKGROUND_LOCATION -> c.getString(R.string.f_bgloc_title, app) to
                c.getString(R.string.f_bgloc_body, (v["uses"] ?: 0.0).toInt())
            Kind.REPEATED_EXITS -> c.getString(R.string.exits_finding_title, app) to c.getString(R.string.exits_finding_body, (v["count"] ?: 0.0).toInt())
            Kind.NOISY_NOTIFICATIONS -> c.getString(R.string.irq_finding_title, app, (v["times"] ?: 0.0).toInt()) to
                (c.getString(R.string.irq_finding_body) + ((v["screenOn"] ?: 0.0).toInt().takeIf { it > 0 }
                    ?.let { " " + c.resources.getQuantityString(R.plurals.irq_finding_screen, it, it) } ?: ""))
            Kind.DOZE_ALARM -> c.getString(R.string.f_dozealarm_title, app, dur("interval")) to
                c.getString(R.string.f_dozealarm_body, dur("interval"))
            Kind.SCREEN_OFF_DRAIN -> c.getString(R.string.f_off_title) to
                c.getString(R.string.f_off_body, Format.number(v["percentPerHour"] ?: 0.0, 1) + " %", dur("seconds"))
            Kind.BATTERY_WORN -> c.getString(R.string.f_worn_title) to
                (v["health"]?.let { c.getString(R.string.f_worn_body, Format.percent(it)) } ?: c.getString(R.string.f_worn_body_unknown))
            Kind.LONG_UPTIME -> c.getString(R.string.f_uptime_title, dur("seconds")) to c.getString(R.string.f_uptime_body)
            Kind.SLOW_ANIMATIONS -> c.getString(R.string.f_anim_title) to
                c.getString(R.string.f_anim_body, Format.number(v["scale"] ?: 1.0, 1))
            Kind.UNUSED_APPS -> c.resources.getQuantityString(
                R.plurals.f_unused_title, (v["count"] ?: 0.0).toInt(), (v["count"] ?: 0.0).toInt(),
            ) to c.getString(R.string.f_unused_body, bytes("bytes"), f.apps.joinToString(", "))
        }
        val action = when (f.fix) {
            Diagnosis.Fix.STORAGE_SETTINGS -> c.getString(R.string.fix_storage)
            Diagnosis.Fix.APP_INFO -> c.getString(R.string.fix_app_info, app)
            Diagnosis.Fix.BATTERY_SAVER -> c.getString(R.string.fix_saver)
            Diagnosis.Fix.BATTERY_USAGE -> c.getString(R.string.fix_battery_usage)
            Diagnosis.Fix.DEVELOPER_OPTIONS -> c.getString(R.string.fix_developer)
            Diagnosis.Fix.NOTIFICATION_SETTINGS -> c.getString(R.string.irq_fix, app)
            Diagnosis.Fix.NONE -> null
        }
        return Text(title, body, action)
    }

    /** "1.2 GB today, more than on any of the last 13 days. 900 MB of it over mobile data. A normal day is 40 MB." */
    fun unusualData(c: Context, today: Double, mobile: Double, usual: Double, days: Int): String {
        fun size(b: Double) = Format.bytes(b.toLong()).toString()
        return listOfNotNull(
            c.resources.getQuantityString(R.plurals.unusual_data_today, days, size(today), days),
            if (mobile >= 1_000_000) c.getString(R.string.unusual_mobile_part, size(mobile)) else null,
            if (usual >= 1_000_000) c.getString(R.string.unusual_normal_day, size(usual)) else c.getString(R.string.unusual_normal_none),
        ).joinToString(" ")
    }

    /** "3 h 10 min on screen today, more than on any of the last 13 days. A normal day is 25 min." */
    fun unusualScreen(c: Context, today: Double, usual: Double, days: Int): String = listOf(
        c.resources.getQuantityString(R.plurals.unusual_screen_today, days, Format.duration(today.toLong()), days),
        if (usual >= 60) c.getString(R.string.unusual_normal_day, Format.duration(usual.toLong())) else c.getString(R.string.unusual_normal_none),
    ).joinToString(" ")

    /** Only increases become findings, so the direction is always up; the new version name rides in [Diagnosis.Finding.apps]. */
    private fun sinceUpdate(c: Context, f: Diagnosis.Finding): Pair<String, String> {
        val v = f.values
        val change = SinceUpdate.Change(
            SinceUpdate.Metric.entries[(v["metric"] ?: 0.0).toInt()], SinceUpdate.Direction.UP, v["before"] ?: 0.0, v["after"] ?: 0.0,
        )
        val app = f.app ?: ""
        val sentence = UpdateText.sentence(c, app, change, (v["time"] ?: 0.0).toLong(), f.apps.firstOrNull())
        return c.getString(R.string.f_since_title, app) to c.getString(R.string.f_since_body, sentence)
    }
}

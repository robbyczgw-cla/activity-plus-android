package xyz.activityplus.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.MainActivity
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.appLabel
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.data.StatusItem
import xyz.activityplus.android.ui.StatusText
import kotlin.math.abs

/** Which values each widget instance shows; chosen in [WidgetConfigActivity]. */
object WidgetPrefs {
    private fun sp(c: Context) = c.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    val defaultValue = listOf(StatusItem.POWER)
    val defaultPanel = listOf(
        StatusItem.POWER, StatusItem.BATTERY, StatusItem.TIME_LEFT,
        StatusItem.TEMPERATURE, StatusItem.RAM_FREE, StatusItem.NETWORK,
    )

    fun items(c: Context, id: Int, fallback: List<StatusItem>): List<StatusItem> =
        sp(c).getString("w.$id", null)?.split(",")?.mapNotNull { n -> StatusItem.entries.find { it.name == n } }
            ?.takeIf { it.isNotEmpty() } ?: fallback

    fun setItems(c: Context, id: Int, items: List<StatusItem>) =
        sp(c).edit().putString("w.$id", items.joinToString(",") { it.name }).apply()

    fun remove(c: Context, ids: IntArray) = sp(c).edit().apply { ids.forEach { remove("w.$it") } }.apply()
}

/** Draws all widgets from one snapshot. Called by the service every 30 s while the screen is on. */
object WidgetUpdater {
    fun updateAll(context: Context, s: Snapshot, allowed: () -> Boolean = { true }) {
        val awm = AppWidgetManager.getInstance(context)
        val settings = ActivityPlusApp.instance.prefs.current
        awm.getAppWidgetIds(ComponentName(context, ValueWidget::class.java)).forEach { update(context, awm, it, s, settings, Kind.VALUE, allowed) }
        awm.getAppWidgetIds(ComponentName(context, PanelWidget::class.java)).forEach { update(context, awm, it, s, settings, Kind.PANEL, allowed) }
        awm.getAppWidgetIds(ComponentName(context, BatteryWidget::class.java)).forEach { update(context, awm, it, s, settings, Kind.BATTERY, allowed) }
        // Night check and history graph change slowly: redrawn every five minutes at most.
        SlowWidgets.updateAll(context, awm, s.timeMillis, allowed)
    }

    fun hasWidgets(context: Context): Boolean {
        val awm = AppWidgetManager.getInstance(context)
        return listOf(ValueWidget::class.java, PanelWidget::class.java, BatteryWidget::class.java)
            .any { awm.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() } || SlowWidgets.hasWidgets(context)
    }

    enum class Kind { VALUE, PANEL, BATTERY }

    fun update(context: Context, awm: AppWidgetManager, id: Int, s: Snapshot, settings: Settings, kind: Kind, allowed: () -> Boolean = { true }) {
        val views = when (kind) {
            Kind.VALUE -> value(context, id, s, settings)
            Kind.PANEL -> panel(context, id, s, settings)
            Kind.BATTERY -> battery(context, s)
        }
        val open = PendingIntent.getActivity(
            context, 100, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.root, open)
        if (allowed()) awm.updateAppWidget(id, views)
    }

    private fun value(c: Context, id: Int, s: Snapshot, settings: Settings): RemoteViews {
        val item = WidgetPrefs.items(c, id, WidgetPrefs.defaultValue).first()
        return RemoteViews(c.packageName, R.layout.widget_value).apply {
            setTextViewText(R.id.label, StatusText.label(c, item))
            setTextColor(R.id.label, StatusText.color(item, s, settings.colorMode) ?: 0xFF9AA0BC.toInt())
            val value = StatusText.value(item, s, settings)?.toString()
            setTextViewText(R.id.value, value ?: "–")
            // One phrase for the whole widget, with a spoken "no value" where it shows the dash.
            setContentDescription(R.id.root, spoken(c, StatusText.label(c, item), value))
        }
    }

    private fun spoken(c: Context, label: String, value: String?) =
        c.getString(R.string.a11y_label_value, label, value ?: c.getString(R.string.a11y_no_value))

    private val cells = listOf(
        Triple(R.id.cell0, R.id.label0, R.id.value0), Triple(R.id.cell1, R.id.label1, R.id.value1),
        Triple(R.id.cell2, R.id.label2, R.id.value2), Triple(R.id.cell3, R.id.label3, R.id.value3),
        Triple(R.id.cell4, R.id.label4, R.id.value4), Triple(R.id.cell5, R.id.label5, R.id.value5),
    )

    private fun panel(c: Context, id: Int, s: Snapshot, settings: Settings): RemoteViews {
        val items = WidgetPrefs.items(c, id, WidgetPrefs.defaultPanel).take(6)
        val v = RemoteViews(c.packageName, R.layout.widget_panel)
        cells.forEachIndexed { i, (cell, label, value) ->
            val item = items.getOrNull(i)
            if (item == null) {
                v.setViewVisibility(cell, View.INVISIBLE); return@forEachIndexed
            }
            v.setViewVisibility(cell, View.VISIBLE)
            v.setTextViewText(label, StatusText.label(c, item))
            v.setTextColor(label, StatusText.color(item, s, settings.colorMode) ?: 0xFF9AA0BC.toInt())
            val text = StatusText.value(item, s, settings)?.toString()
            v.setTextViewText(value, text ?: "–")
            // The cell reads as "Power, 3.2 W"; its two texts are hidden from TalkBack in the layout.
            v.setContentDescription(cell, spoken(c, StatusText.label(c, item), text))
        }
        v.setViewVisibility(R.id.row2, if (items.size > 3) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.updated, android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(s.timeMillis)))
        v.setTextViewText(R.id.footer, footer(c, s))
        return v
    }

    /** "Most today: Chrome 0.7 Wh", or the charging line while plugged in. */
    internal fun footer(c: Context, s: Snapshot): String {
        val b = s.battery
        if (b.plugged) {
            if (!b.charging) return pluggedStatusText(c, b.status)
            val w = b.avgPowerMw?.takeIf { it > 0 } ?: return c.getString(R.string.status_charging)
            return c.getString(R.string.notif_charging, Format.watts(w).toString()) +
                (b.timeLeftSeconds?.let { " · " + c.getString(R.string.widget_full_in, Format.duration(it)) } ?: "")
        }
        val now = System.currentTimeMillis()
        val day = ActivityPlusApp.dayKey(now)
        val top = runCatching { ActivityPlusApp.instance.history.energy(day, day) }.getOrNull()
            // An empty footer would look like a broken widget; early in the day there is simply nothing yet.
            ?.firstOrNull { !it.pkg.startsWith("#") && it.pkg != c.packageName } ?: return c.getString(R.string.es_widget_nothing_today)
        return c.getString(R.string.widget_most_today, c.appLabel(top.pkg), Format.energy(top.mwh).toString())
    }

    private fun pluggedStatusText(c: Context, status: xyz.activityplus.android.core.ChargeStatus): String = when (status) {
        xyz.activityplus.android.core.ChargeStatus.FULL -> c.getString(R.string.status_full)
        xyz.activityplus.android.core.ChargeStatus.NOT_CHARGING -> c.getString(R.string.status_not_charging)
        else -> c.getString(R.string.status_charging)
    }

    private fun battery(c: Context, s: Snapshot): RemoteViews {
        val b = s.battery
        val v = RemoteViews(c.packageName, R.layout.widget_battery)
        v.setImageViewBitmap(R.id.ring, ring(b.levelFraction, b.plugged))
        v.setContentDescription(R.id.ring, c.getString(R.string.a11y_widget_ring, Format.percent(b.levelFraction)))
        val power = b.avgPowerMw?.let { Format.watts(abs(it)).toString() }
        val line1 = listOfNotNull(power, b.percentPerHour?.let { (if (it > 0) "+" else "") + Format.number(it, 1) + " %/h" }).joinToString(" · ")
        v.setTextViewText(R.id.line1, line1.ifEmpty { "–" })
        v.setTextViewText(
            R.id.line2,
            b.timeLeftSeconds?.let {
                c.getString(if (b.charging) R.string.widget_full_in else R.string.widget_left, Format.duration(it))
            } ?: if (b.plugged) pluggedStatusText(c, b.status) else c.getString(R.string.status_discharging),
        )
        return v
    }

    /** Charge ring: green, amber below 30 %, red below 15 %; a bolt while plugged in. */
    private fun ring(level: Double, plugged: Boolean): Bitmap {
        val size = 300
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = 30f
        val rect = RectF(stroke, stroke, size - stroke, size - stroke)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        p.color = 0x33FFFFFF
        c.drawArc(rect, 0f, 360f, false, p)
        p.color = when {
            level < 0.15 -> 0xFFE5484D.toInt()
            level < 0.30 -> 0xFFF2A33A.toInt()
            else -> 0xFF26A862.toInt()
        }
        c.drawArc(rect, -90f, (360 * level).toFloat().coerceAtLeast(1f), false, p)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); textSize = 84f
        }
        val label = Format.number(level * 100, 0) + "%"
        c.drawText(label, size / 2f, size / 2f + 28f, text)
        if (plugged) {
            text.textSize = 48f
            c.drawText("⚡", size / 2f, size / 2f + 92f, text)
        }
        return bmp
    }

    /**
     * Refresh with the monitor's reading when it is recent; otherwise (live status off, after a restart)
     * take one reading here, so the widgets never sit empty. Called off the main thread (BaseWidget).
     * It never starts the background samplers.
     */
    fun refreshFromScratch(context: Context, allowed: () -> Boolean = { true }) {
        val now = System.currentTimeMillis()
        val s = ActivityPlusApp.instance.monitor.latest.value?.takeIf { now - it.timeMillis < FRESH_MS }
            ?: runCatching { xyz.activityplus.android.core.SystemSampler(context.applicationContext).sample() }.getOrNull()
        if (s != null) updateAll(context, s, allowed)
        else SlowWidgets.updateAll(context, AppWidgetManager.getInstance(context), now, allowed)
    }

    /** A monitor reading this old is still good enough for a widget refresh. */
    private const val FRESH_MS = 2 * 60_000L
}

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        asyncRefresh { allowed -> WidgetUpdater.refreshFromScratch(context.applicationContext, allowed) }
    }

    protected fun asyncRefresh(block: (() -> Boolean) -> Unit) {
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        fun finish() { if (finished.compareAndSet(false, true)) pending.finish() }
        val worker = scope.launch {
            try { runCatching { block { !finished.get() } } } finally { finish() }
        }
        scope.launch {
            delay(8_000)
            worker.cancel()
            finish()
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) = WidgetPrefs.remove(context, ids)
}

class ValueWidget : BaseWidget()
class PanelWidget : BaseWidget()
class BatteryWidget : BaseWidget()
class NightWidget : BaseWidget()

class HistoryWidget : BaseWidget() {
    /** The graph is drawn for the widget's size, so a resize draws it again. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        asyncRefresh { allowed -> SlowWidgets.redrawHistory(context.applicationContext, id, allowed) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        super.onDeleted(context, ids)
        HistoryWidgetPrefs.remove(context, ids)
    }
}

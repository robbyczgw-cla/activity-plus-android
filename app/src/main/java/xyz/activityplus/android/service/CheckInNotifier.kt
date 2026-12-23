package xyz.activityplus.android.service

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.NewAppProbation
import xyz.activityplus.android.core.OsUpdate
import xyz.activityplus.android.data.OsUpdateLoader
import xyz.activityplus.android.data.Prefs
import xyz.activityplus.android.data.ProbationLoader
import xyz.activityplus.android.ui.screens.metricLabel
import xyz.activityplus.android.ui.screens.osUpdateTitle
import xyz.activityplus.android.ui.screens.probationFlagText
import java.time.Instant
import java.time.ZoneId

/**
 * Tells the result of the two things Activity+ watches over days: a new app that stands out after its
 * three days, and a system update after which something got clearly worse. Looked at once a day during
 * waking hours, each result told once, and nothing at all when everything is fine.
 */
class CheckInNotifier(
    private val context: Context,
    private val prefs: Prefs,
    private val alerts: AlertEngine,
    private val scope: CoroutineScope,
) {
    /** The day already looked at; null after a start, so a restart may look again (what was told is remembered). */
    @Volatile private var lastDay: String? = null

    fun check(now: Long, screenOn: Boolean) {
        // Only with the screen on: the look reads several stores, and nobody would see the result anyway.
        if (!screenOn || !prefs.current.alerts) return
        val today = ActivityPlusApp.dayKey(now)
        if (today == lastDay || Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour !in HOURS) return
        lastDay = today
        scope.launch(Dispatchers.IO) {
            // Two independent results: one that cannot be read must not swallow the other.
            runCatching { newApps(now) }.onFailure { Log.w(TAG, "new apps not checked", it) }
            runCatching { systemUpdate(now) }.onFailure { Log.w(TAG, "system update not checked", it) }
        }
    }

    private fun newApps(now: Long) {
        val told = ProbationLoader.told(context)
        val news = ProbationLoader.load(context, now).entries.filter {
            it.status == NewAppProbation.Status.READY_NOTABLE && NewAppProbation.dismissKey(it.pkg, it.installedMillis) !in told
        }
        if (news.isEmpty()) return
        ProbationLoader.markTold(context, news)
        val single = news.singleOrNull()
        val title = if (single != null) context.getString(R.string.prob_notify_title, single.label)
        else context.resources.getQuantityString(R.plurals.prob_notify_many, news.size, news.size)
        val body = if (single != null) single.flags.joinToString(" · ") { probationFlagText(context, it) }
        else news.joinToString(", ") { it.label }
        alerts.notify("newApps", now, 0, title, body, tab = "APPS")
    }

    private fun systemUpdate(now: Long) {
        val verdict = OsUpdateLoader.load(context, now).verdict as? OsUpdate.Verdict.Compared ?: return
        val worse = verdict.deltas.filter { it.worse }
        if (worse.isEmpty() || verdict.afterDays < MIN_DAYS_TO_TELL) return
        // The update's own time is the mark, so the same update is told once and the next one again.
        val mark = "osUpdate.told"
        if (prefs.lastAlert(mark) == verdict.event.timeMillis) return
        prefs.setLastAlert(mark, verdict.event.timeMillis)
        alerts.notify(
            "osUpdate", now, 0, context.getString(R.string.osu_notify_title),
            context.getString(R.string.osu_notify_body, osUpdateTitle(context, verdict.event), worse.joinToString(", ") { metricLabel(context, it.metric) }),
            tab = "BATTERY",
        )
    }

    private companion object {
        const val TAG = "CheckInNotifier"
        val HOURS = 9..21
        /** The card compares from two days on; a message on its own needs a firmer basis. */
        const val MIN_DAYS_TO_TELL = 4
    }
}

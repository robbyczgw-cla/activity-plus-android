package xyz.activityplus.android.ui.screens

import android.app.NotificationManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.theme.Metric

/*
 * Shared pieces for missing data. The rule: a card whose data is not there yet stays in place and
 * says why and when that changes; what this phone can never show collapses into one quiet line
 * at the end of the screen ([NotReportedNote]).
 *
 * Data read off the main thread comes as a Loaded (ui/Live.kt, rememberLoadedResult), and each of its
 * three states has a view: the value; "Loading…" where the card is already there ([LoadNote]); and
 * that it could not be read ([LoadNote] inside a card, [UnreadCard] for a card that has nothing else).
 * rememberLoaded, which folds loading and failed into null, is for parts that may stay away silently.
 */

/**
 * Battery per app with nothing measured: without usage access Activity+ cannot tell which app is on
 * screen, so that is the reason to give, with the way to allow it; otherwise it simply has not run yet.
 */
@Composable
fun DrainEmptyCard(title: String, access: Boolean) {
    val context = LocalContext.current
    Card {
        CardHeader(title, Metric.Energy)
        Spacer(Modifier.height(8.dp))
        Note(stringResource(if (access) R.string.drain_empty else R.string.es_drain_needs_access))
        if (!access) {
            TextButton(onClick = { Actions.usageAccess(context) }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.access_button) + " ›")
            }
        }
    }
}

/**
 * In place of data that is not there: "Loading…" while it is read, and that it could not be read when
 * the reading failed. Without the second a failed reading would look like one that never ends.
 */
@Composable
fun LoadNote(result: Loaded<*>, modifier: Modifier = Modifier, @StringRes loading: Int = R.string.loading) {
    Note(stringResource(if (result is Loaded.Failed) R.string.fix063_read_failed else loading), modifier)
}

/**
 * In place of a whole card whose data could not be read: its heading and that note, so the card does not
 * vanish without a word. Nothing while the data loads; that gap lasts a moment and ends by itself.
 */
@Composable
fun UnreadCard(result: Loaded<*>, title: String, color: Color, icon: ImageVector? = null) {
    if (result !is Loaded.Failed) return
    Card {
        CardHeader(title, color, icon)
        Spacer(Modifier.height(8.dp))
        LoadNote(result)
    }
}

/**
 * Under the live status switch while Android does not let Activity+ notify: the switch is on, the status
 * bar stays empty and no alert comes, and nothing else would say why. Nothing when notifications are allowed.
 */
@Composable
fun NotificationsOffNote() {
    val context = LocalContext.current
    // Checked again on every return: the button below leads to the page where they are switched on.
    val allowed = remember(rememberResumes()) { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    if (allowed) return
    Note(stringResource(R.string.es_notifications_off))
    TextButton(onClick = { Actions.appNotifications(context) }, contentPadding = PaddingValues(0.dp)) {
        Text(stringResource(R.string.es_notifications_open) + " ›")
    }
}

/** "Not reported by this phone: Cameras, Sensors." Nothing when [parts] is empty. */
@Composable
fun NotReportedNote(parts: List<String>) {
    if (parts.isEmpty()) return
    Note(stringResource(R.string.es_hw_not_reported, parts.joinToString(", ")), Modifier.padding(horizontal = 4.dp))
}

/**
 * Below the app detail's sections. Those come only when they concern the app, and four of them need
 * a grant; without this line a short detail would look broken rather than quiet.
 */
@Composable
fun AppDetailCoverage(onPro: () -> Unit) {
    val context = LocalContext.current
    // Checked again on every return: the grant is given on the pro page or from a computer.
    val granted = remember(rememberResumes()) { ProShell.hasComputerGrant(context) && ProShell.hasBatteryStats(context) }
    AppDetailCoverageContent(granted, onPro)
}

@Composable
fun AppDetailCoverageContent(granted: Boolean, onPro: () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Note(stringResource(R.string.es_detail_sections))
    if (!granted) {
        Spacer(Modifier.height(4.dp))
        Note(stringResource(R.string.es_detail_grant))
        TextButton(onClick = onPro, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.es_set_up) + " ›") }
    }
}

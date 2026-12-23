package xyz.activityplus.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppUsage
import xyz.activityplus.android.core.appLabel
import xyz.activityplus.android.core.DrainTracker
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.Interrupters
import xyz.activityplus.android.core.SYSTEM_ROW
import xyz.activityplus.android.core.UsageCost
import xyz.activityplus.android.data.UsageBaseline
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.theme.LocalSurfaces
import java.time.Instant
import java.time.ZoneId

@Composable
fun UsageAccessCard() {
    val context = LocalContext.current
    Card {
        Text(stringResource(R.string.access_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.padding(top = 4.dp))
        Note(stringResource(R.string.access_body))
        Button(
            onClick = { Actions.usageAccess(context) },
            modifier = Modifier.padding(top = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) { Text(stringResource(R.string.access_button)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected,
                onClick = { onSelect(o) },
                label = { Text(label(o), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = LocalSurfaces.current.cardRaised,
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    }
}

/** Display name for a package, including the synthetic rows. */
fun appName(context: Context, pkg: String, labels: Map<String, String>): String = when (pkg) {
    DrainTracker.SCREEN_OFF -> context.getString(R.string.row_screen_off)
    DrainTracker.SCREEN_ON_OTHER -> context.getString(R.string.row_screen_on_other)
    SYSTEM_ROW -> context.getString(R.string.row_system)
    else -> labels[pkg] ?: context.appLabel(pkg)
}

/** Per-app usage plus measured energy for a range of days ending today. */
data class AppsData(
    val apps: List<AppUsage>,
    /** pkg to (mWh, seconds on screen while measured). */
    val energy: Map<String, Pair<Double, Double>>,
    /** Each app's usual day over the seven days before today, for "unusual" badges; empty for longer ranges. */
    val usualEnergy: Map<String, Double>,
    /** Notification interruptions in the range, counted in the same pass over the usage events. */
    val interruptions: Interrupters.Tally = Interrupters.Tally.EMPTY,
    /** What a normal day looks like for data and time on screen; empty for longer ranges. */
    val usual: UsageBaseline.Baseline = UsageBaseline.Baseline(emptyMap(), emptyMap()),
) {
    val labels: Map<String, String> = apps.associate { it.pkg to it.label }
}

fun loadApps(days: Int, withStorage: Boolean): AppsData {
    val now = System.currentTimeMillis()
    // Calendar days, not multiples of 24 hours: the week of a clock change has a day of 23 or 25 hours,
    // and the range would start an hour off, on the day before in spring.
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val firstDay = today.minusDays(days - 1L)
    val from = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val interruptions = Interrupters.Counter(from, ActivityPlusApp::dayKey, excludePackage = app.packageName)
    val apps = app.usage.read(from, now, withStorage, interruptions)
    val energy = app.history.energy(firstDay.toString(), today.toString())
        .associate { it.pkg to (it.mwh to it.seconds) }
    val usual = if (days == 1) {
        UsageCost.usualDay(app.history.energyByDay(today.minusDays(7).toString()), today.toString())
    } else emptyMap()
    val baseline = if (days == 1) UsageBaseline.load(app, today, now) else UsageBaseline.Baseline(emptyMap(), emptyMap())
    return AppsData(apps, energy, usual, interruptions.result(), baseline)
}

const val DAY = 86_400_000L

package xyz.activityplus.android.ui.screens

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.BatteryState
import xyz.activityplus.android.core.Forecast
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.components.Meter
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.Segmented
import xyz.activityplus.android.ui.theme.Metric
import xyz.activityplus.android.ui.theme.forText
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.floor

/** A what-if calculation in the forecast card. No alarm, new history reads or background work. */
@Composable
internal fun BatteryPlanner(b: BatteryState, profile: Forecast.Profile?, now: Long) {
    if (b.plugged || b.charging || b.levelFraction !in 0.0..1.0 || b.levelFraction == 0.0) return
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    var minuteOfDay by rememberSaveable {
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        mutableIntStateOf(if (hour in 6..20) 22 * 60 else 7 * 60)
    }
    var reserve by rememberSaveable { mutableIntStateOf(15) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        DisposableEffect(context) {
            val picker = TimePickerDialog(
                context,
                { _, hour, minute -> minuteOfDay = hour * 60 + minute },
                minuteOfDay / 60, minuteOfDay % 60, DateFormat.is24HourFormat(context),
            )
            picker.setOnDismissListener { choosing = false }
            picker.show()
            onDispose {
                picker.setOnDismissListener(null)
                picker.dismiss()
            }
        }
    }

    val fraction = reserve / 100.0
    // Re-evaluate the learned curve only once a minute, even though the live card refreshes every second.
    val rate = b.percentPerHour.takeUnless { profile?.ready == true }
    val plan = remember(profile, now / 60_000, minuteOfDay, b.levelFraction, reserve, rate, zone) {
        Forecast.plan(profile, now, LocalTime.of(minuteOfDay / 60, minuteOfDay % 60), b.levelFraction, fraction, rate, zone)
    }
    val time = forecastClock(context, plan.target, now)
    HorizontalDivider(Modifier.padding(vertical = 14.dp))
    Text(
        stringResource(R.string.planner_title), style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
    FilledTonalButton(
        onClick = { choosing = true },
        modifier = Modifier.padding(vertical = 6.dp).fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Icon(Icons.Outlined.Edit, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.planner_until, time))
    }
    Note(stringResource(R.string.planner_reserve))
    Spacer(Modifier.height(4.dp))
    Segmented(listOf(10, 15, 20, 30), reserve, { Format.percent(it / 100.0) }) { reserve = it }

    Spacer(Modifier.height(10.dp))
    plan.remaining?.let { left ->
        // Round the estimate down so a result labelled "below reserve" never reads as meeting it.
        val points = floor(left * 100 + 1e-8)
        val color = if (points >= reserve) Metric.Energy else Metric.Warn
        val label = when {
            points == 0.0 -> stringResource(R.string.planner_empty)
            points >= reserve -> stringResource(R.string.planner_enough, Format.percent(points / 100))
            else -> stringResource(R.string.planner_low, Format.percent(points / 100))
        }
        Text(label, style = MaterialTheme.typography.titleMedium, color = color.forText())
        val marker = MaterialTheme.colorScheme.onSurface
        Box(
            Modifier.fillMaxWidth().height(22.dp).drawWithContent {
                drawContent()
                val x = size.width * fraction.toFloat()
                drawLine(marker, Offset(x, 3.dp.toPx()), Offset(x, size.height - 3.dp.toPx()), 2.dp.toPx())
            },
            contentAlignment = Alignment.Center,
        ) { Meter(left, color) }
        Note(stringResource(if (plan.byPattern) R.string.planner_pattern else R.string.planner_current))
    }
    // A sub-minute deadline can produce a meaningless four-digit budget.
    if (plan.budget <= 0.0) {
        Note(stringResource(R.string.planner_charge))
    } else if (plan.budget < 100.0) {
        val limit = if (plan.budget < 0.1) "< " + Format.number(0.1, 1)
            else Format.number(floor(plan.budget * 10 + 1e-8) / 10, 1)
        Note(stringResource(R.string.planner_budget, "$limit %/h"))
    }
}

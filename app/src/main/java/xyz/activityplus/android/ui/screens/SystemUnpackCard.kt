package xyz.activityplus.android.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.SystemUnpacker
import xyz.activityplus.android.core.SystemUnpacker.Area
import xyz.activityplus.android.core.SystemUnpacker.AreaSummary
import xyz.activityplus.android.data.SystemUnpackLoader
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Meter
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.StatLine
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.theme.Metric
import xyz.activityplus.android.ui.theme.forText

private const val TOP_AREAS = 5

/**
 * Unpacks Android System and Google Play Services partial wakelocks since the last charge
 * into plain-language areas, with safe deep links to relevant system settings.
 */
@Composable
fun SystemUnpackCard(onPro: () -> Unit) {
    val context = LocalContext.current
    val resumes = rememberResumes()
    val loaded = rememberLoadedResult(refresh = resumes) { SystemUnpackLoader.load(context) }
    val state = when (loaded) {
        Loaded.Loading -> null
        Loaded.Failed -> SystemUnpackLoader.State.Failed
        is Loaded.Value -> loaded.value
    }
    SystemUnpackContent(state, onPro)
}

/** [state] is null while the first reading is loading. */
@Composable
internal fun SystemUnpackContent(state: SystemUnpackLoader.State?, onPro: () -> Unit) {
    Card {
        CardHeader(
            title = stringResource(R.string.sysunpack_title),
            color = Metric.Energy,
            icon = Icons.Outlined.Layers,
            caption = stringResource(R.string.sysunpack_caption),
        )
        Spacer(Modifier.height(8.dp))
        when (state) {
            null -> Note(stringResource(R.string.loading))
            SystemUnpackLoader.State.NeedsGrant -> {
                Note(stringResource(R.string.sysunpack_needs_grant))
                TextButton(onClick = onPro, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.es_set_up) + " ›")
                }
            }
            SystemUnpackLoader.State.Failed -> Note(stringResource(R.string.sysunpack_failed))
            is SystemUnpackLoader.State.Ready -> ReadyBody(state.result)
        }
    }
}

@Composable
private fun ReadyBody(result: SystemUnpacker.Result) {
    val significant = SystemUnpacker.significantAreas(result)
    if (significant.isEmpty()) {
        Note(stringResource(R.string.sysunpack_quiet))
        return
    }
    StatLine(stringResource(R.string.sysunpack_total), formatMs(result.totalMs), Metric.Energy)
    val split = when {
        result.gmsMs > 0L && result.systemMs > 0L ->
            stringResource(R.string.sysunpack_split, formatMs(result.gmsMs), formatMs(result.systemMs))
        result.gmsMs > 0L ->
            stringResource(R.string.sysunpack_gms_only, formatMs(result.gmsMs))
        result.systemMs > 0L ->
            stringResource(R.string.sysunpack_system_only, formatMs(result.systemMs))
        else -> null
    }
    if (split != null) Note(split)
    Spacer(Modifier.height(6.dp))
    significant.take(TOP_AREAS).forEach { area ->
        AreaRow(area, totalMs = result.totalMs)
    }
    if (significant.size > TOP_AREAS) {
        Note(pluralStringResource(R.plurals.sysunpack_more, significant.size - TOP_AREAS, significant.size - TOP_AREAS))
    }
    Spacer(Modifier.height(6.dp))
    Note(stringResource(R.string.sysunpack_note))
}

@Composable
private fun AreaRow(summary: AreaSummary, totalMs: Long) {
    val context = LocalContext.current
    val share = if (totalMs > 0L) summary.wakelockMs.toDouble() / totalMs.toDouble() else 0.0
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(areaTitleRes(summary.area)),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.sysunpack_duration_share, formatMs(summary.wakelockMs), Format.percent(share)),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Metric.Energy.forText(),
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(4.dp))
        Meter(fraction = share, color = Metric.Energy, height = 5.dp)
        Spacer(Modifier.height(4.dp))
        val hint = if (summary.area == Area.OTHER && !summary.topRawTag.isNullOrBlank()) {
            stringResource(R.string.sysunpack_hint_other_tag, summary.topRawTag)
        } else {
            stringResource(areaHintRes(summary.area))
        }
        Note(hint)
        areaSettingsLink(summary.area)?.let { (labelRes, action) ->
            TextButton(
                onClick = { openSettingsSafely(context, action) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(stringResource(labelRes) + " ›", textAlign = TextAlign.Start)
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val seconds = if (ms <= 0L) 0L else ((ms + 500L) / 1000L).coerceAtLeast(1L)
    return Format.duration(seconds)
}

private fun openSettingsSafely(context: Context, action: String) {
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@StringRes
private fun areaTitleRes(area: Area): Int = when (area) {
    Area.LOCATION -> R.string.sysunpack_area_location
    Area.SYNC -> R.string.sysunpack_area_sync
    Area.NEARBY -> R.string.sysunpack_area_nearby
    Area.MESSAGING -> R.string.sysunpack_area_messaging
    Area.BACKUP -> R.string.sysunpack_area_backup
    Area.TELEPHONY -> R.string.sysunpack_area_telephony
    Area.AUDIO_MEDIA -> R.string.sysunpack_area_audio
    Area.OTHER -> R.string.sysunpack_area_other
}

@StringRes
private fun areaHintRes(area: Area): Int = when (area) {
    Area.LOCATION -> R.string.sysunpack_hint_location
    Area.SYNC -> R.string.sysunpack_hint_sync
    Area.NEARBY -> R.string.sysunpack_hint_nearby
    Area.MESSAGING -> R.string.sysunpack_hint_messaging
    Area.BACKUP -> R.string.sysunpack_hint_backup
    Area.TELEPHONY -> R.string.sysunpack_hint_telephony
    Area.AUDIO_MEDIA -> R.string.sysunpack_hint_audio
    Area.OTHER -> R.string.sysunpack_hint_other
}

private fun areaSettingsLink(area: Area): Pair<Int, String>? = when (area) {
    Area.LOCATION -> R.string.sysunpack_open_location to Settings.ACTION_LOCATION_SOURCE_SETTINGS
    Area.SYNC -> R.string.sysunpack_open_sync to Settings.ACTION_SYNC_SETTINGS
    Area.NEARBY -> R.string.sysunpack_open_nearby to Settings.ACTION_BLUETOOTH_SETTINGS
    else -> null
}

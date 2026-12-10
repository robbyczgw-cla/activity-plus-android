package xyz.activityplus.android.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Grading
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.activityplus.android.R
import xyz.activityplus.android.core.AppReport
import xyz.activityplus.android.core.AppReport.Grade
import xyz.activityplus.android.core.AppReport.Missing
import xyz.activityplus.android.data.AppReportLoader
import xyz.activityplus.android.share.ReportCardImage
import xyz.activityplus.android.share.ShareActions
import xyz.activityplus.android.ui.AppReportExtras
import xyz.activityplus.android.ui.AppReportText
import xyz.activityplus.android.ui.Loaded
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.CardHeader
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberLoadedResult
import xyz.activityplus.android.ui.theme.Metric

sealed interface AppReportState {
    data object Loading : AppReportState
    data object Failed : AppReportState
    /** "#system" and the other summary rows: no single app to mark. */
    data object NotAnApp : AppReportState
    data class Ready(val card: AppReport.Card, val extras: AppReportExtras) : AppReportState
}

/** Top of the app detail sheet. Reads all stores once off the main thread; the loader keeps the result a few minutes. */
@Composable
fun AppReportCard(pkg: String, label: String, onPro: () -> Unit, onSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val state = if (pkg.startsWith("#")) AppReportState.NotAnApp else {
        when (val r = rememberLoadedResult(pkg) { AppReportLoader.load(context) }) {
            Loaded.Loading -> AppReportState.Loading
            Loaded.Failed -> AppReportState.Failed
            is Loaded.Value -> AppReportState.Ready(
                r.value.card(pkg),
                AppReportExtras(r.value.batteryMwh, r.value.growthDays, r.value.sensors[pkg].orEmpty()),
            )
        }
    }
    AppReportContent(state, AppReportText.shareName(context, pkg, label), onPro, onSettings)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppReportContent(state: AppReportState, name: String, onPro: () -> Unit, onSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Card {
        CardHeader(stringResource(R.string.ar_title), Metric.Energy, Icons.AutoMirrored.Outlined.Grading)
        Note(stringResource(R.string.ar_caption))
        Spacer(Modifier.height(10.dp))
        val ready = when (state) {
            AppReportState.Loading -> { Note(stringResource(R.string.loading)); return@Card }
            AppReportState.Failed -> { Note(stringResource(R.string.ar_failed)); return@Card }
            AppReportState.NotAnApp -> { Note(stringResource(R.string.ar_not_app)); return@Card }
            is AppReportState.Ready -> state
        }
        val card = ready.card
        val shown = card.shown
        if (shown.isNotEmpty() && shown.all { it.missing == Missing.NO_USAGE_ACCESS }) {
            Note(stringResource(R.string.ar_no_access))
            return@Card
        }

        OverallRow(card)
        Spacer(Modifier.height(8.dp))
        shown.forEach { r ->
            val line = AppReportText.line(context, r, ready.extras)
            CategoryRow(AppReportText.name(context, r.category), r.mark?.grade, line)
        }
        val needsGrant = shown.any { it.missing == Missing.NEEDS_GRANT }
        val turnedOff = shown.any { it.missing == Missing.TURNED_OFF }
        if (needsGrant || turnedOff) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (needsGrant) TextButton(onClick = onPro) { Text(stringResource(R.string.es_set_up)) }
                if (turnedOff) TextButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Note(stringResource(R.string.ar_scale))
        Note(stringResource(R.string.ar_fair))
        // Nothing to share without a single mark.
        if (card.graded > 0) {
            val failed = { Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show() }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    // Drawing and writing the PNG is work for the background; the sheet opens on the main thread.
                    scope.launch {
                        val intent = withContext(Dispatchers.IO) {
                            runCatching {
                                val title = context.getString(R.string.ar_share_title, name)
                                ShareActions.imageIntent(context, title, ReportCardImage.render(AppReportText.image(context, name, card, ready.extras)))
                            }.getOrNull()
                        }
                        if (intent == null || !ShareActions.shareImage(context, intent)) failed()
                    }
                }) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share_image))
                }
                TextButton(onClick = {
                    val report = AppReportText.text(context, name, card, ready.extras)
                    if (!ShareActions.shareText(context, report.title, report.text)) failed()
                }) { Text(stringResource(R.string.share_text)) }
            }
        }
    }
}

@Composable
private fun OverallRow(card: AppReport.Card) {
    val context = LocalContext.current
    val title = stringResource(R.string.ar_overall, card.overall?.name ?: "–")
    val detail = AppReportText.overall(context, card)
    val coverage = AppReportText.coverage(context, card)
    val spoken = listOfNotNull(
        card.overall?.let { stringResource(R.string.ar_overall_a11y, it.name) }, detail, coverage,
    ).joinToString(". ")
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
        GradeTile(card.overall, 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Note(detail)
            coverage?.let { Note(it) }
        }
    }
}

@Composable
private fun CategoryRow(name: String, grade: Grade?, line: String) {
    val spoken = listOfNotNull(name, grade?.let { stringResource(R.string.ar_mark_a11y, it.name) }, line).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradeTile(grade, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Note(line)
        }
    }
}

/** The letter on its colour, the same as on the shared image. A fixed size that large text does not overflow. */
@Composable
private fun GradeTile(grade: Grade?, size: Dp) {
    val fill = Color(ReportCardImage.color(grade)).let { if (grade == null) it.copy(alpha = 0.3f) else it }
    val ink = when (grade) {
        null -> MaterialTheme.colorScheme.onSurface
        Grade.B, Grade.D -> Color(0xFF0E1024)
        else -> Color.White
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(fill), contentAlignment = Alignment.Center) {
        val fontSize = with(LocalDensity.current) { (size * 0.55f).toSp() }
        Text(grade?.name ?: "–", color = ink, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

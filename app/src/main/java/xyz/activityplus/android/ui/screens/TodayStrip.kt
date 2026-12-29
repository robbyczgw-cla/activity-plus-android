package xyz.activityplus.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.ui.components.CardShape
import xyz.activityplus.android.ui.components.IconTile
import xyz.activityplus.android.ui.components.LARGE_TEXT
import xyz.activityplus.android.ui.components.cardEdge
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric

/** Uses the same calendar day and packages as the rankings. No second query or live counter. */
@Composable
internal fun TodayStrip(data: AppsData, onSort: (AppSort) -> Unit) {
    val (seconds, bytes) = remember(data) {
        data.apps.sumOf { it.screenSeconds } to data.apps.sumOf { it.totalBytes }
    }
    val screen: @Composable (Modifier) -> Unit = {
        DailyMetric(it, Icons.Outlined.Timer, Metric.Memory, stringResource(R.string.today_screen),
            Format.duration(seconds)) { onSort(AppSort.SCREEN) }
    }
    val traffic: @Composable (Modifier) -> Unit = {
        DailyMetric(it, Icons.Outlined.DataUsage, Metric.Network, stringResource(R.string.today_data),
            Format.bytes(bytes).toString()) { onSort(AppSort.DATA) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(CardShape).background(LocalSurfaces.current.card).cardEdge()) {
        if (LocalDensity.current.fontScale >= LARGE_TEXT || maxWidth < 310.dp) {
            Column { screen(Modifier.fillMaxWidth()); traffic(Modifier.fillMaxWidth()) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                screen(Modifier.weight(1f))
                traffic(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DailyMetric(
    modifier: Modifier, icon: ImageVector, tint: Color, label: String, value: String, onClick: () -> Unit,
) {
    Row(
        modifier.heightIn(min = 60.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.tab_apps), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint, 30.dp)
        Column {
            Text(label, style = MaterialTheme.typography.bodySmall, color = LocalSurfaces.current.muted)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

package xyz.activityplus.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.activityplus.android.R
import xyz.activityplus.android.core.WindowLayout
import xyz.activityplus.android.ui.Actions
import xyz.activityplus.android.ui.app
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Chevron
import xyz.activityplus.android.ui.components.IconTile
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.rememberResumes
import xyz.activityplus.android.ui.rememberUsageAccess
import xyz.activityplus.android.ui.theme.BrandEnd
import xyz.activityplus.android.ui.theme.BrandStart
import xyz.activityplus.android.ui.theme.LocalSurfaces
import xyz.activityplus.android.ui.theme.Metric
import xyz.activityplus.android.ui.theme.forGraphic
import xyz.activityplus.android.ui.theme.forText

@Composable
fun OnboardingScreen(onRequestNotifications: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val notifications = remember(rememberResumes()) {
        if (Build.VERSION.SDK_INT < 33) null
        else context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    WelcomeContent(
        initiallyLive = app.prefs.current.live,
        access = rememberUsageAccess(),
        notifications = notifications,
        onUsageAccess = { Actions.usageAccess(context) },
        onRequestNotifications = onRequestNotifications,
        onNotificationSettings = { Actions.notificationSettings(context, context.packageName) },
        onStart = { live ->
            // MainActivity uses this setting when it completes onboarding and starts the service.
            if (live != app.prefs.current.live) app.prefs.update { it.copy(live = live) }
            onDone()
        },
    )
}

@Composable
internal fun WelcomeContent(
    initiallyLive: Boolean,
    access: Boolean,
    notifications: Boolean?, // No runtime notification permission before Android 13.
    onUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onNotificationSettings: () -> Unit,
    onStart: (Boolean) -> Unit,
) {
    var live by rememberSaveable { mutableStateOf(initiallyLive) }
    var requested by rememberSaveable { mutableStateOf(false) }
    val intro: @Composable ColumnScope.() -> Unit = {
        WelcomeHeader()
        Text(stringResource(R.string.welcome_intro), style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, tint = Metric.Energy.forGraphic(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Note(stringResource(R.string.onb_point_private))
        }
        Card {
            Toggle(
                stringResource(R.string.welcome_record),
                stringResource(if (live) R.string.welcome_record_on else R.string.welcome_record_off),
                live,
            ) { live = it }
        }
    }
    val permissions: @Composable ColumnScope.() -> Unit = {
        Text(
            stringResource(R.string.welcome_optional),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        PermissionCard(
            icon = Icons.Outlined.Apps, color = Metric.Cpu,
            title = stringResource(R.string.onb_access_title),
            body = stringResource(R.string.welcome_usage),
            action = stringResource(R.string.access_button),
            granted = access, onClick = onUsageAccess,
        )
        if (live && notifications != null) {
            // A repeated permission request can silently do nothing after denial. Always give
            // the user a path back to the setting, and never re-prompt on our own.
            PermissionCard(
                icon = Icons.Outlined.Notifications, color = Metric.Memory,
                title = stringResource(R.string.onb_notif_title),
                body = stringResource(R.string.onb_notif_body),
                action = stringResource(if (requested) R.string.es_notifications_open else R.string.onb_notif_button),
                granted = notifications,
                onClick = {
                    if (requested) onNotificationSettings() else {
                        requested = true
                        onRequestNotifications()
                    }
                },
            )
        }
        Note(stringResource(R.string.onb_later))
    }
    // Reserve room for Start even on a short screen. Permissions never block the first visit.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        val lanes = WindowLayout.lanes(maxWidth.value)
        val spacing = Arrangement.spacedBy(12.dp)
        Column(
            Modifier.widthIn(max = WindowLayout.maxContentDp(lanes).dp).fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = spacing,
            ) {
                if (lanes == 1) {
                    intro()
                    permissions()
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = spacing, content = intro)
                        Column(Modifier.weight(1f), verticalArrangement = spacing, content = permissions)
                    }
                }
            }
            Button(
                onClick = { onStart(live) },
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 52.dp),
            ) {
                Text(stringResource(R.string.onb_start))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeHeader() {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // painterResource cannot load adaptive icons, so rebuild the icon from its layers.
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(BrandStart, BrandEnd))),
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (AppLanguage.supported) LanguageRow(compact = true)
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    color: Color,
    title: String,
    body: String,
    action: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = if (granted) Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite } else Modifier,
        onClick = if (granted) null else onClick, onClickLabel = action,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, color, 30.dp)
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = LocalSurfaces.current.muted)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (granted) {
                Icon(Icons.Outlined.CheckCircle, null, tint = Metric.Energy.forGraphic(), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.welcome_granted), color = Metric.Energy.forText(), style = MaterialTheme.typography.labelLarge)
            } else {
                val primary = MaterialTheme.colorScheme.primary
                Text(action, color = primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
                Chevron(tint = primary)
            }
        }
    }
}

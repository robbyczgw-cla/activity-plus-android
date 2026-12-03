package xyz.activityplus.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import xyz.activityplus.android.R
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.ui.components.Card
import xyz.activityplus.android.ui.components.Note
import xyz.activityplus.android.ui.components.tapRow

/** Where the step "allow Activity+ in Shizuku" stands. */
internal enum class AllowStep { START_FIRST, ASK, DENIED, ALLOWED }

/**
 * [refused] is the answer to the last request made from this screen. It counts only while Shizuku still
 * waits for one: when Shizuku was stopped since, the step is back at "start it first", not at "denied".
 */
internal fun allowStep(shizuku: ProShell.Access, refused: Boolean): AllowStep = when (shizuku) {
    ProShell.Access.SHIZUKU -> AllowStep.ALLOWED
    ProShell.Access.SHIZUKU_PERMISSION -> if (refused) AllowStep.DENIED else AllowStep.ASK
    else -> AllowStep.START_FIRST
}

@Composable
fun GrantSetupScreen() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var checks by remember { mutableIntStateOf(0) }
    var attempted by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) checks++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val state = remember(checks) { ProShell.shizukuState(context) }
    val permissions = remember(checks) { ProShell.availableGrants(context) }
    val results = remember(checks) { ProShell.grantResults(permissions) { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } }
    val complete = ProShell.COMPUTER_GRANTS.all { results[it] == true } && results.values.all { it }
    fun openShizuku() {
        context.packageManager.getLaunchIntentForPackage(ProShell.SHIZUKU_PACKAGE)?.let { runCatching { context.startActivity(it) } }
    }
    Screen(title = stringResource(R.string.setup_open), subtitle = stringResource(R.string.setup_intro)) {
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.setup_install_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(if (state == ProShell.Access.SHIZUKU_NOT_INSTALLED) R.string.setup_not_installed else R.string.setup_installed))
            if (state == ProShell.Access.SHIZUKU_NOT_INSTALLED) OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ProShell.SHIZUKU_PACKAGE}"))) }
                    .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) } }
            }) { Text(stringResource(R.string.pro_get_shizuku)) }
        } }
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.setup_start_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(R.string.setup_start_body))
            Note(stringResource(when (state) {
                ProShell.Access.SHIZUKU_NOT_INSTALLED -> R.string.setup_install_first
                ProShell.Access.SHIZUKU_NOT_RUNNING -> R.string.setup_not_running
                ProShell.Access.SHIZUKU_TOO_OLD -> R.string.setup_old
                else -> R.string.setup_running
            }))
            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }) { Text(stringResource(R.string.setup_developer_button)) }
            if (state != ProShell.Access.SHIZUKU_NOT_INSTALLED) OutlinedButton(onClick = ::openShizuku) { Text(stringResource(R.string.pro_open_shizuku)) }
        } }
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.setup_allow_title), style = MaterialTheme.typography.titleMedium)
            val step = allowStep(state, denied)
            Note(stringResource(when (step) {
                AllowStep.ALLOWED -> R.string.setup_allowed
                AllowStep.DENIED -> R.string.setup_denied
                AllowStep.ASK -> R.string.setup_allow_body
                AllowStep.START_FIRST -> R.string.setup_start_first
            }))
            if (state == ProShell.Access.SHIZUKU_PERMISSION) Button(onClick = {
                runCatching { ProShell.requestPermission { granted -> denied = !granted; checks++ } }.onFailure { denied = true; checks++ }
            }) { Text(stringResource(R.string.pro_permission_button)) }
            if (step == AllowStep.DENIED) OutlinedButton(onClick = ::openShizuku) { Text(stringResource(R.string.pro_open_shizuku)) }
        } }
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.setup_grant_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(R.string.setup_grant_body))
            Button(enabled = state == ProShell.Access.SHIZUKU && !busy, onClick = {
                busy = true
                scope.launch { try { ProShell.grantPermanently(context); attempted = true; checks++ } finally { busy = false } }
            }) { Text(stringResource(R.string.setup_grant_button)) }
            if (state != ProShell.Access.SHIZUKU) Note(stringResource(R.string.setup_allow_first))
            results.forEach { (permission, granted) ->
                Note(stringResource(if (granted) R.string.setup_granted else R.string.setup_missing, permission.substringAfterLast('.')))
            }
            if (attempted && !complete) Note(stringResource(R.string.setup_failed), Modifier.padding(top = 8.dp))
            if (complete) Note(stringResource(R.string.setup_wait), Modifier.padding(top = 8.dp))
        } }
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.setup_done_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(if (complete) R.string.setup_done else R.string.setup_not_done))
        } }
        item(fullWidth = true) { Card {
            Text(stringResource(R.string.pro_pc_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(R.string.pro_pc_body))
            val command = ProShell.computerCommand(context)
            Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.tapRow(stringResource(R.string.a11y_copy_command)) {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", command))
                })
            Note(stringResource(R.string.setup_wait))
        } }
    }
}

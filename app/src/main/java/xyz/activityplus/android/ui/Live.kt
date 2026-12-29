package xyz.activityplus.android.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.activityplus.android.ActivityPlusApp
import xyz.activityplus.android.core.ForegroundTracker
import xyz.activityplus.android.core.SYSTEM_ROW
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.data.Monitor
import xyz.activityplus.android.data.Settings
import xyz.activityplus.android.ui.theme.LocalSurfaces

val app get() = ActivityPlusApp.instance

/**
 * Live data while the screen is visible: registers with the monitor between ON_START and ON_STOP.
 * [fastMillis] lets a screen ask for faster samples (the battery screen uses one per second).
 */
@Composable
fun rememberLive(fastMillis: Long = 2000L): Pair<Snapshot?, Monitor.Series> {
    val owner = LocalLifecycleOwner.current
    val settings by app.prefs.settings.collectAsState()
    DisposableEffect(owner, settings.intervalSeconds, fastMillis) {
        val interval = (settings.intervalSeconds * 1000L).coerceAtMost(fastMillis)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> app.monitor.register("ui", interval)
                Lifecycle.Event.ON_STOP -> app.monitor.unregister("ui")
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            app.monitor.unregister("ui")
        }
    }
    val s by app.monitor.latest.collectAsStateWithLifecycle()
    val series by app.monitor.series.collectAsStateWithLifecycle()
    return s to series
}

@Composable
fun rememberSettings(): Settings = app.prefs.settings.collectAsState().value

/** Re-checks usage access whenever the screen comes back (the user may have just granted it). */
@Composable
fun rememberUsageAccess(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(ForegroundTracker.hasUsageAccess(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.value = ForegroundTracker.hasUsageAccess(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state.value
}

/** Read and written on the main thread only: a plain map, and many rows load their icon at once. */
// 96 × 96 ARGB icons. Keep roughly 3.4 MiB even after browsing hundreds of packages.
private val iconCache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(96)

@Composable
fun AppIcon(pkg: String, size: Dp = 36.dp) {
    // Keyed: produceState keeps its value when only its key changes, and a row of a list without keys
    // that now shows another app would keep the icon of the one before.
    val bitmap by key(pkg) {
        produceState(initialValue = iconCache[pkg]) {
            if (value == null && !pkg.startsWith("#")) {
                val loaded = withContext(Dispatchers.IO) {
                    app.usage.icon(pkg)?.let { d: Drawable -> d.toBitmap(96, 96).asImageBitmap() }
                }
                if (loaded != null) iconCache.put(pkg, loaded)
                value = loaded
            }
        }
    }
    val b = bitmap
    if (b != null) {
        Image(b, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4)))
    } else {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(LocalSurfaces.current.cardRaised),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when (pkg) {
                    SYSTEM_ROW -> "A"
                    xyz.activityplus.android.core.DrainTracker.SCREEN_OFF -> "☾"
                    else -> "·"
                },
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/**
 * What a view knows about data it reads off the main thread. Only the first reading can be [Loading]
 * or [Failed]: once there is a [Value] it stays until a newer one replaces it (see [Loaded.after]).
 */
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Value<T>(val value: T) : Loaded<T>
    data object Failed : Loaded<Nothing>

    val valueOrNull: T? get() = (this as? Value)?.value
}

internal fun <T, R> Loaded<T>.map(transform: (T) -> R): Loaded<R> = when (this) {
    is Loaded.Value -> Loaded.Value(transform(value))
    Loaded.Loading -> Loaded.Loading
    Loaded.Failed -> Loaded.Failed
}

/** What to show once a reading ended as [next]: a failed refresh keeps the value from before. */
internal fun <T> Loaded<T>.after(next: Loaded<T>): Loaded<T> = if (next is Loaded.Failed && this is Loaded.Value) this else next

/**
 * Runs [block] on IO and says where the reading stands. [keys] name what is read (an app, a range of
 * days): when one changes, the old value belongs to something else and is dropped. [refresh] only says
 * "read again" (a minute passed, the user came back from Android's settings): the value on screen stays
 * until the new one is there, so a card does not blink out and in, and stays when that reading fails.
 */
@Composable
fun <T> rememberLoadedResult(vararg keys: Any?, refresh: Any? = null, block: suspend () -> T): Loaded<T> {
    val state = remember(*keys) { mutableStateOf<Loaded<T>>(Loaded.Loading) }
    LaunchedEffect(state, refresh) {
        val next = try {
            Loaded.Value(withContext(Dispatchers.IO) { block() })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("ActivityPlus", "Could not load data", e)
            Loaded.Failed
        }
        state.value = state.value.after(next)
    }
    return state.value
}

/**
 * [rememberLoadedResult] for views that have nothing to say without the data: null while loading and
 * after a failed first reading. A view that shows a loading note needs the result itself, or the note
 * would stay for good when the reading failed.
 */
@Composable
fun <T> rememberLoaded(vararg keys: Any?, refresh: Any? = null, block: suspend () -> T): T? =
    rememberLoadedResult(*keys, refresh = refresh, block = block).valueOrNull

/** Refresh expensive reports only while visible, including after a long time in the background. */
@Composable
fun rememberReportMinute(): Int {
    val owner = LocalLifecycleOwner.current
    val token = remember { mutableStateOf(0) }
    LaunchedEffect(owner) {
        var last = android.os.SystemClock.elapsedRealtime()
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - last >= 60_000L) {
                    token.value++
                    last = now
                }
                delay(60_000L - (now - last))
            }
        }
    }
    return token.value
}

/** Counts returns to the screen, as a key for data the user may have just changed in system settings. */
@Composable
fun rememberResumes(): Int {
    val owner = LocalLifecycleOwner.current
    val count = remember { mutableStateOf(0) }
    DisposableEffect(owner) {
        // addObserver replays ON_RESUME to a new observer of a screen that is already resumed. Counting that
        // changed the key right after the first composition, so every loader keyed on it started twice.
        var attached = false
        val observer = LifecycleEventObserver { _, event -> if (attached && event == Lifecycle.Event.ON_RESUME) count.value++ }
        owner.lifecycle.addObserver(observer)
        attached = true
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return count.value
}

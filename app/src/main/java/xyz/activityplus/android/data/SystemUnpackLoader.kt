package xyz.activityplus.android.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import xyz.activityplus.android.core.SystemUnpacker
import xyz.activityplus.android.pro.ProShell
import xyz.activityplus.android.pro.ShellService

/**
 * Reads `dumpsys batterystats -c` on demand when the user looks at the System Unpacker card
 * and caches the unpacked result for [KEEP_MS] so tab switches do not re-dump the report.
 */
object SystemUnpackLoader {
    sealed interface State {
        data object NeedsGrant : State
        data object Failed : State
        data class Ready(val result: SystemUnpacker.Result) : State
    }

    /** Five-minute in-memory cache. */
    const val KEEP_MS = 5 * 60_000L

    @Volatile private var cached: Pair<Long, SystemUnpacker.Result>? = null

    suspend fun load(context: Context, now: Long = System.currentTimeMillis()): State {
        if (!ProShell.hasComputerGrant(context)) {
            forget()
            return State.NeedsGrant
        }
        cached?.takeIf { now - it.first in 0..KEEP_MS }?.let { return State.Ready(it.second) }
        return try {
            val result = ProShell.streamWithGrant(context, ShellService.BATTERY) { lines ->
                SystemUnpacker.unpack(lines)
            }
            if (!result.recognized) {
                State.Failed
            } else {
                cached = now to result
                State.Ready(result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            State.Failed
        }
    }

    fun forget() {
        cached = null
    }
}

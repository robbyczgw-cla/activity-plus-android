package xyz.activityplus.android.service

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import xyz.activityplus.android.core.ExitLog
import xyz.activityplus.android.data.ExitStore
import java.util.concurrent.atomic.AtomicBoolean

object ExitLogSampler {
    private const val PERIOD = 3_600_000L
    private val running = AtomicBoolean(false)
    @Volatile private var lastAttempt = 0L
    @Volatile private var lastSuccess: Long? = null
    fun hasGrant(context: Context) = context.checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED
    fun onTick(context: Context, scope: CoroutineScope, now: Long) {
        if (Build.VERSION.SDK_INT < 30 || now - lastAttempt < PERIOD || !hasGrant(context)) return
        if (!running.compareAndSet(false, true)) return
        lastAttempt = now
        scope.launch(Dispatchers.IO) {
            try {
                if (!HeavyWork.mayRun(context, lastSuccess?.let { now - it }, PERIOD)) { lastAttempt = now - PERIOD + 60_000; return@launch }
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val packages = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
                val am = context.getSystemService(ActivityManager::class.java)
                val exits = packages.flatMap { pkg ->
                    am.getHistoricalProcessExitReasons(pkg, 0, 0).map { e ->
                        ExitLog.Exit(pkg, e.timestamp, e.pid, e.reason, e.importance, e.description.orEmpty())
                    }
                }
                ExitStore.get(context).save(exits, now)
                lastSuccess = now
            } catch (e: Exception) { Log.w("ExitLogSampler", "Could not read process exits", e) }
        // Not in a finally: on a scope that was just cancelled (the service stopping) the block never starts,
        // and the flag of this process-wide object would stay set until the process ends.
        }.invokeOnCompletion { running.set(false) }
    }
}

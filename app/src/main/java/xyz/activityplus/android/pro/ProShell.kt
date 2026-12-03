package xyz.activityplus.android.pro

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import xyz.activityplus.android.BuildConfig
import kotlin.coroutines.resume

/**
 * How the pro mode reaches the system reports: a DUMP grant from a computer, or Shizuku. Both can
 * add [EXTRA_GRANTS] for the per-app counters, the battery data and exact power readings.
 * Nothing here runs unless the user taps "Measure now", or, with the computer grant, one of the app's
 * own readers asks for its report: the battery report (BackgroundSampler), app ops (SensorLogSampler),
 * thermalservice when throttling starts (ThermalRecorder), and alarm, jobscheduler and deviceidle when
 * the Battery screen shows their cards.
 */
object ProShell {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4712

    enum class Access { DUMP, SHIZUKU, SHIZUKU_PERMISSION, SHIZUKU_NOT_RUNNING, SHIZUKU_NOT_INSTALLED, SHIZUKU_TOO_OLD }

    val Access.ready get() = this == Access.DUMP || this == Access.SHIZUKU

    /**
     * What a normal app may read with grants from a computer, tested on Android 15: batterystats
     * needs all three; meminfo and cpuinfo stay closed to apps (SELinux), so that route gives
     * no memory and CPU per app (the reports it does give: ShellService.OPEN_WITH_DUMP).
     */
    val COMPUTER_GRANTS = listOf(
        "android.permission.DUMP",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.INTERACT_ACROSS_USERS",
    )

    /**
     * Read-only extras since 0.4.0, also grantable from a shell: BATTERY_STATS opens Android's per-app
     * counters (wakeups, wakelocks, CPU, jobs) and the battery's own data (state of health, dates);
     * ACCESS_FINE_POWER_MONITORS gives exact power per component instead of coarse, noisy values.
     * The latter sits behind a feature flag (off in the Android 16 release emulator): pm grant fails
     * with "Unknown permission" where the phone does not define it, so only [extraGrants] are offered.
     */
    val EXTRA_GRANTS = listOf("android.permission.BATTERY_STATS", FINE_POWER_MONITORS)
    private const val FINE_POWER_MONITORS = "android.permission.ACCESS_FINE_POWER_MONITORS"

    /** Only permissions defined by this phone can be granted. */
    fun availableGrants(context: Context): List<String> = (COMPUTER_GRANTS + EXTRA_GRANTS).filter { isDefined(context, it) }

    /** The [EXTRA_GRANTS] this phone knows. */
    fun extraGrants(context: Context): List<String> = EXTRA_GRANTS.filter { isDefined(context, it) }

    /** Whether the phone can grant exact power readings at all. */
    fun finePowerMonitorsExist(context: Context) = Build.VERSION.SDK_INT >= 36 && isDefined(context, FINE_POWER_MONITORS)

    private fun isDefined(context: Context, permission: String) =
        runCatching { context.packageManager.getPermissionInfo(permission, 0) }.isSuccess

    fun computerCommand(context: Context) = (COMPUTER_GRANTS + extraGrants(context))
        .joinToString(" && ") { "pm grant ${BuildConfig.APPLICATION_ID} $it" }.let { "adb shell \"$it\"" }

    /** Per-app counters and battery data (SystemHealthManager, BatteryManager); see [EXTRA_GRANTS]. */
    fun hasBatteryStats(context: Context): Boolean =
        context.checkSelfPermission("android.permission.BATTERY_STATS") == PackageManager.PERMISSION_GRANTED

    /** Exact power monitor readings (Android 16+). Without it the readings are coarse but still there. */
    fun hasFinePowerMonitors(context: Context): Boolean = Build.VERSION.SDK_INT >= 36 &&
        context.checkSelfPermission(FINE_POWER_MONITORS) == PackageManager.PERMISSION_GRANTED

    fun missingExtraGrants(context: Context): List<String> =
        extraGrants(context).filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    /**
     * Grants [extraGrants] to Activity+ itself through Shizuku, once; like the computer grant they stay
     * after restarts. Only these fixed pm grant lines are allowed in [ShellService].
     */
    suspend fun grantExtrasWithShizuku(context: Context): Boolean {
        if (shizukuState(context) != Access.SHIZUKU) return false
        for (permission in missingExtraGrants(context)) {
            runShizuku(context, ShellService.grantCommand(permission))
        }
        return missingExtraGrants(context).isEmpty()
    }

    /** Results always come from Android's permission check, including after a command fails. */
    suspend fun grantPermanently(context: Context): Map<String, Boolean> {
        val permissions = availableGrants(context)
        if (shizukuState(context) == Access.SHIZUKU) {
            for (permission in permissions) {
                if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    try { runShizuku(context, ShellService.grantCommand(permission)) }
                    // Shizuku's service did not bind in time: a failed command like any other, not a cancelled caller.
                    catch (_: kotlinx.coroutines.TimeoutCancellationException) { }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { /* Re-check below, then offer a retry. */ }
                }
            }
        }
        return grantResults(permissions) { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    internal fun grantResults(permissions: List<String>, isGranted: (String) -> Boolean): Map<String, Boolean> =
        permissions.associateWith(isGranted)

    /** State of the Shizuku route alone, whatever the computer grant says. */
    fun shizukuState(context: Context): Access {
        val installed = runCatching { context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0) }.isSuccess
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!running) return if (installed) Access.SHIZUKU_NOT_RUNNING else Access.SHIZUKU_NOT_INSTALLED
        // Both calls throw when Shizuku stops between the ping and them; screens ask this while composing.
        return runCatching {
            when {
                Shizuku.isPreV11() -> Access.SHIZUKU_TOO_OLD
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> Access.SHIZUKU
                else -> Access.SHIZUKU_PERMISSION
            }
        }.getOrDefault(Access.SHIZUKU_NOT_RUNNING)
    }

    /** Shizuku first: it reads all three reports; the computer grant only the battery one. */
    fun access(context: Context): Access {
        val shizuku = shizukuState(context)
        if (shizuku == Access.SHIZUKU) return shizuku
        return if (hasComputerGrant(context)) Access.DUMP else shizuku
    }

    /** The computer grant alone, whatever Shizuku says. */
    fun hasComputerGrant(context: Context): Boolean =
        COMPUTER_GRANTS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** One of the reports available through the computer grant. */
    suspend fun readWithGrant(context: Context, command: String): String =
        withGrant(context, command) { it.readText() }

    /** Read a report line by line without retaining it all in memory. */
    suspend fun <T> streamWithGrant(context: Context, command: String, block: (Sequence<String>) -> T): T =
        withGrant(context, command) { block(it.lineSequence()) }

    private suspend fun <T> withGrant(context: Context, command: String, block: (java.io.BufferedReader) -> T): T {
        require(command in ShellService.OPEN_WITH_DUMP) { "not open to apps: $command" }
        check(hasComputerGrant(context)) { "no computer grant" }
        return CommandDeadline.run { resources ->
            val p = ProcessBuilder(command.split(' ')).redirectErrorStream(true).start()
            resources.add(java.io.Closeable {
                p.destroyForcibly()
                runCatching { p.inputStream.close() }
                runCatching { p.errorStream.close() }
                runCatching { p.outputStream.close() }
            })
            val input = p.inputStream
            input.bufferedReader().use(block).also { p.waitFor() }
        }
    }

    private suspend fun runShizuku(context: Context, command: String): String {
        val service = service(context)
        return CommandDeadline.run { resources ->
            val pipe = service.run(command)
            resources.add(pipe)
            val input = ParcelFileDescriptor.AutoCloseInputStream(pipe)
            resources.add(input)
            input.bufferedReader().readText().also { pipe.checkError() }
        }
    }

    /** Shows Shizuku's own dialog; [onResult] gets true when the user allows Activity+, false also when Shizuku is gone. */
    fun requestPermission(onResult: (Boolean) -> Unit) {
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                Shizuku.removeRequestPermissionResultListener(this)
                onResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (e: Exception) {
            // Shizuku throws without its binder: it stopped after the screen last looked.
            Shizuku.removeRequestPermissionResultListener(listener)
            onResult(false)
        }
    }

    /** Runs one of [ShellService.ALLOWED] and returns its output. */
    suspend fun run(context: Context, command: String): String {
        require(command in ShellService.ALLOWED)
        return when (access(context)) {
            // With the DUMP grant the app itself may read the reports.
            Access.DUMP -> readWithGrant(context, command)
            Access.SHIZUKU -> runShizuku(context, command)
            else -> error("pro mode not available")
        }
    }

    private var bound: IShellService? = null

    private suspend fun service(context: Context): IShellService {
        bound?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("report")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
        return withTimeout(15_000) {
            suspendCancellableCoroutine { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val s = IShellService.Stub.asInterface(binder)
                        bound = s
                        if (cont.isActive) cont.resume(s)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        bound = null
                    }
                }
                Shizuku.bindUserService(args, connection)
            }
        }
    }
}

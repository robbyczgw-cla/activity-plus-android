package xyz.activityplus.android.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import xyz.activityplus.android.core.SampleDetail
import xyz.activityplus.android.core.Snapshot
import xyz.activityplus.android.core.SystemSampler

/**
 * The one sampling loop of the app. Screens, the status notification and the tile register as
 * clients with the interval they need; the loop runs at the shortest one and stops when nobody
 * listens. Keeps the last minutes in memory for sparklines.
 */
class Monitor(context: Context) {
    private val sampler = SystemSampler(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private class Request(val interval: Long, val detail: (Long) -> SampleDetail)
    private val clients = HashMap<String, Request>()
    // A restart while a blocking read finishes must not run two samplers against the same counters.
    private val sampling = Mutex()
    private var loop: Job? = null
    /** Ends the wait between two samples early. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val _latest = MutableStateFlow<Snapshot?>(null)
    val latest: StateFlow<Snapshot?> = _latest.asStateFlow()

    private val _series = MutableStateFlow(Series())
    val series: StateFlow<Series> = _series.asStateFlow()

    @Synchronized
    fun register(client: String, intervalMillis: Long, detail: (Long) -> SampleDetail = { SampleDetail.FULL }) {
        val shortest = clients.values.minOfOrNull { it.interval }
        val added = clients.put(client, Request(intervalMillis, detail)) == null
        if (loop?.isActive != true) {
            loop = scope.launch { run() }
        } else if (added || shortest != null && intervalMillis < shortest) {
            // The screen came on, or a new client wants details absent from the last service tick.
            wake.trySend(Unit)
        }
    }

    @Synchronized
    fun unregister(client: String) {
        clients.remove(client)
        if (clients.isEmpty()) {
            loop?.cancel()
            loop = null
        }
    }

    /**
     * A fresh battery reading outside the loop. battery() keeps no rate counters; it only feeds the unit
     * learner (GaugeUnits), where a count lost between two threads costs nothing. Null when the phone
     * refuses: the reading is several calls into Android's battery service, and a vendor's may throw.
     * Caught here once, so no caller needs a guard of its own.
     */
    fun batteryNow() = runCatching { sampler.battery() }.getOrNull()

    @Synchronized
    private fun interval(): Long = clients.values.minOfOrNull { it.interval } ?: 5_000L

    @Synchronized
    private fun detail(now: Long): SampleDetail = clients.values.maxOfOrNull { it.detail(now) } ?: SampleDetail.LIVE

    private val recentCurrent = ArrayDeque<Pair<Long, Double>>()

    /** Adds the ~30 s average of the current; drops it after a plug change so rates do not mix. */
    private fun smoothed(s: Snapshot): Snapshot {
        val ma = s.battery.currentMa ?: return s
        val sign = ma >= 0
        if (recentCurrent.isNotEmpty() && (recentCurrent.last().second >= 0) != sign) recentCurrent.clear()
        recentCurrent.addLast(s.timeMillis to ma)
        while (recentCurrent.isNotEmpty() && s.timeMillis - recentCurrent.first().first > 30_000) recentCurrent.removeFirst()
        return s.copy(battery = s.battery.copy(avgCurrentMa = recentCurrent.sumOf { it.second } / recentCurrent.size))
    }

    private suspend fun run() {
        while (currentCoroutineContext().isActive) {
            sampling.withLock {
                currentCoroutineContext().ensureActive()
                wake.tryReceive() // a request from before this sample is answered by it
                val now = System.currentTimeMillis()
                val snapshot = runCatching { sampler.sample(now, detail(now)) }.getOrNull()
                currentCoroutineContext().ensureActive()
                if (snapshot != null) {
                    _latest.value = smoothed(snapshot)
                    _series.value = _series.value.adding(snapshot)
                }
            }
            withTimeoutOrNull(interval()) { wake.receive() }
        }
    }

    /** Sparkline data: one point per tick, capped at [CAPACITY]. Only what a screen draws. */
    data class Series(
        val power: List<Double?> = emptyList(),
        val memory: List<Double> = emptyList(),
        val rx: List<Double> = emptyList(),
    ) {
        fun adding(s: Snapshot) = Series(
            power = power.appendPoint(s.battery.powerMw),
            memory = memory.appendPoint(s.memory.usedFraction),
            rx = rx.appendPoint(s.network.rxBytesPerSecond),
        )

        // Each published list is immutable. Copy the retained points only once per tick.
        private fun <T> List<T>.appendPoint(point: T): List<T> {
            val start = (size + 1 - CAPACITY).coerceAtLeast(0)
            return buildList(size - start + 1) {
                for (i in start until this@appendPoint.size) add(this@appendPoint[i])
                add(point)
            }
        }

        companion object {
            const val CAPACITY = 150
        }
    }
}

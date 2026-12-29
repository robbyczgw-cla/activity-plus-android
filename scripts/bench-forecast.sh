#!/usr/bin/env bash
# Compare Forecast.profile with v0.8.0. Requires JDK 17+ and either kotlinc or the
# lib/ directory of an unpacked Gradle distribution (set GRADLE_LIB to use it).
# CPU per call in this JVM only. Excludes database reads, rendering, and GC pauses.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
source_file=app/src/main/java/xyz/activityplus/android/core/Forecast.kt
git show "v0.8.0:$source_file" | sed 's/^object Forecast {/object PreviousForecast {/' > "$tmp/PreviousForecast.kt"
cp "$source_file" "$tmp/Forecast.kt"
cat > "$tmp/ProfileBench.kt" <<'KOTLIN'
import java.lang.management.ManagementFactory
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import xyz.activityplus.android.core.Forecast
import xyz.activityplus.android.core.PreviousForecast

fun main() {
    val timer = ManagementFactory.getThreadMXBean()
    check(timer.isCurrentThreadCpuTimeSupported)
    if (!timer.isThreadCpuTimeEnabled) timer.isThreadCpuTimeEnabled = true
    val zone = ZoneId.of("Europe/Vienna")
    val start = Instant.parse("2026-10-04T22:00:00Z").toEpochMilli()
    val size = 14 * 24 * 60
    fun time(i: Int) = start + i * 60_000L
    println("JVM " + System.getProperty("java.runtime.version"))
    println("$size minutes, 15 warmup pairs + 31 timed pairs, alternating order, median thread CPU per profile")
    for (count in listOf(14, 28, 500)) {
        // Daily, twice daily, then a stress case at the loader's 500-session cap.
        // Keep roughly one tenth of the timeline plugged in across all three cases.
        val sessions = List(count) { i ->
            time(i * size / count)..time(i * size / count + size / (count * 10))
        }.reversed()
        val rows = List(size) { i ->
            val t = time(i)
            val charging = sessions.any { t in it }
            val level = (96 - (i * count % size) * 55 / size) / 100.0
            Forecast.Sample(t, level, charging)
        }
        val oldRows = rows.map { PreviousForecast.Sample(it.ts, it.level, it.charging) }
        val before = mutableListOf<Long>()
        val after = mutableListOf<Long>()
        repeat(46) { run ->
            lateinit var a: PreviousForecast.Profile
            lateinit var b: Forecast.Profile
            fun old() {
                val t = timer.currentThreadCpuTime
                a = PreviousForecast.profile(oldRows, sessions, zone)
                if (run >= 15) before.add(timer.currentThreadCpuTime - t)
            }
            fun current() {
                val t = timer.currentThreadCpuTime
                b = Forecast.profile(rows, sessions, zone)
                if (run >= 15) after.add(timer.currentThreadCpuTime - t)
            }
            if (run % 2 == 0) { old(); current() } else { current(); old() }
            check(a.weekday == b.weekday && a.weekend == b.weekend && a.all == b.all &&
                a.mean == b.mean && a.observedSeconds == b.observedSeconds)
        }
        val oldMs = before.sorted()[before.size / 2] / 1e6
        val newMs = after.sorted()[after.size / 2] / 1e6
        System.out.printf(Locale.ROOT, "%3d sessions: v0.8.0 %.3f ms, current %.3f ms, %.2fx, identical profiles%n",
            count, oldMs, newMs, oldMs / newMs)
    }
}
KOTLIN

flags=(-XX:ActiveProcessorCount=1 -XX:+UseSerialGC -Xmx384m)
if [[ -n ${GRADLE_LIB:-} ]]; then
    stdlib=("$GRADLE_LIB"/kotlin-stdlib-[0-9]*.jar)
    java "${flags[@]}" -cp "$GRADLE_LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
        -no-stdlib -no-reflect -cp "${stdlib[0]}" -d "$tmp/classes" "$tmp"/*.kt
    classpath="$tmp/classes:${stdlib[0]}"
else
    kotlinc "$tmp"/*.kt -include-runtime -d "$tmp/bench.jar"
    classpath="$tmp/bench.jar"
fi
java "${flags[@]}" -Xbatch -cp "$classpath" ProfileBenchKt

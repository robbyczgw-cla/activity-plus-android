package xyz.activityplus.android.core

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * The last crash of Activity+ itself, kept in its own files and shared only when the user shares the
 * self-test. Android 10 and later close a crashing app without a dialog, so without this a tester has
 * nothing to send. Nothing leaves the phone on its own: there is no internet permission.
 */
object CrashLog {
    private const val FILE = "last-crash.txt"
    private const val MAX_CHARS = 12_000

    fun install(context: Context) {
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val trace = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
                file.writeText("${System.currentTimeMillis()}\n${thread.name}\n${trace.take(MAX_CHARS)}")
            }
            previous?.uncaughtException(thread, e)
        }
    }

    class Crash(val timeMillis: Long, val thread: String, val trace: String) {
        /** "IllegalStateException: …", the trace's first line. */
        val headline: String get() {
            val first = trace.lineSequence().firstOrNull().orEmpty()
            val type = first.substringBefore(':')
            return type.substringAfterLast('.') + first.removePrefix(type)
        }
    }

    fun read(context: Context): Crash? = runCatching {
        val lines = File(context.filesDir, FILE).takeIf { it.exists() }?.readText()?.split('\n', limit = 3) ?: return null
        Crash(lines[0].toLong(), lines[1], lines[2])
    }.getOrNull()

    /**
     * For the shared report: code locations ("at xyz.….Card(Card.kt:40)") stay readable, since they name
     * only code running inside Activity+; the messages between them go through [maskLine], as they may
     * name apps.
     */
    fun forShare(trace: String, maskLine: (String) -> String): String = trace.lineSequence().joinToString("\n") { line ->
        if (line.trimStart().startsWith("at ") || line.trimStart().startsWith("...")) line else maskLine(line)
    }
}

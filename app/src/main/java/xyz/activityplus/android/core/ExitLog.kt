package xyz.activityplus.android.core

/** Android's recorded process exits; reason and importance are Android's integer values. */
object ExitLog {
    data class Exit(val pkg: String, val timestamp: Long, val pid: Int, val reason: Int, val importance: Int, val description: String)
    enum class Category { PROBLEM, NORMAL, SYSTEM }

    fun classify(e: Exit): Category = when (e.reason) {
        4, 5, 6, 7, 9 -> Category.PROBLEM
        // Reclaiming memory from apps in the background is Android's normal work, not a fault of the app.
        3 -> system(e)
        1, 8, 10, 11, 12, 15, 16 -> Category.NORMAL
        13 -> if (e.description.contains("[ISOLATED NOT NEEDED]", true) ||
            e.description.contains("[TOO MANY EMPTY PROCS]", true)) Category.NORMAL else system(e)
        else -> system(e)
    }

    // Android commonly reclaims cached processes; only surface unknown exits when visible or running a foreground service.
    private fun system(e: Exit) = if (e.importance <= 200) Category.SYSTEM else Category.NORMAL
    /** Three crashes or ANRs in seven days is a repeated problem, not a single isolated event. */
    fun repeated(exits: List<Exit>) = exits.count { it.reason in 4..6 } >= 3
}

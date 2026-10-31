package xyz.activityplus.android.pro

/** Only the full idle whitelist exempts apps from Doze. Null means an unrecognised report. */
object DeviceIdleParser {
    fun parse(report: String): Set<String>? {
        val lines = report.lines()
        val system = lines.indexOfFirst { it.trim().equals("Whitelist system apps:", true) }
        if (system < 0) return null
        val user = lines.indexOfFirst { it.trim().equals("Whitelist user apps:", true) }
        if (user < 0) {
            // Android omits an empty user section; require another known section to distinguish errors/truncation.
            return if (lines.any { it.trim().equals("Whitelist all app ids:", true) }) emptySet() else null
        }
        val packages = linkedSetOf<String>()
        val pattern = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
        var ended = false
        for (line in lines.drop(user + 1)) {
            val value = line.trim()
            if (value.isEmpty()) continue
            if (value.endsWith(":")) { ended = true; break }
            if (!pattern.matches(value)) return null
            packages += value
        }
        return if (ended) packages else null
    }
}

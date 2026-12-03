package xyz.activityplus.android.core

/** Pure decisions and redaction for the on-demand diagnostic report. */
object SelfTest {
    enum class State { WORKS, EMPTY, NOT_ALLOWED, NEEDS_GRANT, NOT_ON_PHONE, IMPLAUSIBLE, UNREADABLE }

    fun reportState(text: String, recognised: Boolean, count: Int, biggest: Double? = null, capacity: Double? = null): State = when {
        text.contains("permission denial", true) || text.contains("permission denied", true) || text.contains("securityexception", true) -> State.NOT_ALLOWED
        text.isBlank() -> State.EMPTY
        !recognised -> State.UNREADABLE
        biggest != null && ChargeUnit.implausible(biggest, capacity) -> State.IMPLAUSIBLE
        count == 0 -> State.EMPTY
        else -> State.WORKS
    }

    private val PLACEHOLDER = Regex("app[0-9]+")
    private val PLATFORM = listOf("java.", "javax.", "kotlin.", "kotlinx.", "android.", "androidx.", "dalvik.")

    /** Redact identifiers in one pass so each package gets the same placeholder throughout. */
    fun mask(text: String, includeApps: Boolean, knownPackages: Collection<String> = emptyList()): String {
        var result = text
        result = result.replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[email]")
        result = result.replace(Regex("(?<![A-Za-z0-9])(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![A-Za-z0-9])"), "[ip]")
        // IPv6: at least four groups, or a "::"; two colons alone are a clock time ("23:40:12").
        result = result.replace(Regex("(?i)(?<![a-z0-9:])(?:(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{1,4}|(?:[0-9a-f]{1,4}:)*:(?::?[0-9a-f]{1,4})+)(?![a-z0-9:])"), "[ip]")
        result = result.replace(Regex("(?i)(serial(?:[ _-]?number|no)?[=: ]+)[^\\s,]+"), "$1[serial]")
        if (!includeApps) {
            val packages = linkedMapOf<String, String>()
            for (name in knownPackages.filter { it.isNotBlank() }.sortedByDescending { it.length }) {
                val pattern = Regex("(?<![A-Za-z0-9_])" + Regex.escape(name) + "(?![A-Za-z0-9_])")
                result = pattern.replace(result) { packages.getOrPut(name) { "app${packages.size + 1}" } }
            }
            // Match dotted identifiers, including process and component names, conservatively.
            result = result.replace(Regex("(?<![A-Za-z0-9_])(?:[A-Za-z_][A-Za-z0-9_]*\\.)+[A-Za-z_][A-Za-z0-9_]*(?![A-Za-z0-9_])")) { match ->
                val name = match.value
                when {
                    // "app3.SyncService": a known package was replaced above; its class stays the same app.
                    PLACEHOLDER.matches(name.substringBefore('.')) -> name.substringBefore('.')
                    // Classes of the platform and the language name no app, and without them a crash line
                    // ("java.lang.Long cannot be cast to java.lang.Integer") says nothing.
                    PLATFORM.any { name.startsWith(it) } -> name
                    else -> packages.getOrPut(name) { "app${packages.size + 1}" }
                }
            }
        }
        return result
    }
}

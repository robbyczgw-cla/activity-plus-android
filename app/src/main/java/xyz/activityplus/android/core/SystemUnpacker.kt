package xyz.activityplus.android.core

import java.util.EnumMap
import java.util.Locale

/**
 * Unpacks partial wakelocks held by Android System (UID 1000) and Google Play Services
 * (`com.google.android.gms`) from `dumpsys batterystats -c` into plain-language areas.
 *
 * Pure text parsing: no Android imports, single-pass over lines so multi-megabyte reports
 * are never held in memory as one string.
 */
object SystemUnpacker {
    const val SYSTEM_UID = 1000
    const val GMS_PACKAGE = "com.google.android.gms"

    /** Below one minute in total since the last charge, system wakelocks are quiet. */
    const val QUIET_THRESHOLD_MS = 60_000L

    enum class Area {
        LOCATION,
        SYNC,
        NEARBY,
        MESSAGING,
        BACKUP,
        TELEPHONY,
        AUDIO_MEDIA,
        /** Doze itself: its maintenance windows and the check whether the phone lies still. */
        DOZE,
        /** Play Protect, device integrity and similar checks. */
        SECURITY,
        /** Usage statistics, diagnostics uploads and Google's own configuration. */
        DIAGNOSTICS,
        /** Jobs of other packages that run inside the system's uid, such as a maker's update app. */
        APP_JOBS,
        OTHER,
    }

    /** One wakelock tag, shortened for reading, and how long it was held. */
    data class TagTime(val name: String, val ms: Long)

    data class AreaSummary(
        val area: Area,
        val wakelockMs: Long,
        /** Number of distinct wakelock tags that contributed non-zero partial time. */
        val tagCount: Int,
        /** Sum of partial wakelock acquire counts across tags in this area (when reported). */
        val acquireCount: Long,
        val fromGmsMs: Long,
        val fromSystemMs: Long,
        /** Single raw tag with the longest partial wakelock time in this area, so nothing is hidden. */
        val topRawTag: String?,
        val topRawTagMs: Long = 0L,
        /** The longest tags, longest first, at most [TOP_TAGS]. */
        val topTags: List<TagTime> = emptyList(),
        /** For [Area.APP_JOBS]: the packages that started the jobs, longest first. */
        val packages: List<String> = emptyList(),
    )

    data class Result(
        /** Non-zero areas sorted descending by [AreaSummary.wakelockMs]. */
        val areas: List<AreaSummary>,
        val totalMs: Long,
        val gmsMs: Long,
        val systemMs: Long,
        /** Time on battery since the last charge from `9,0,l,bt,...`, in ms. */
        val onBatteryMs: Long?,
        /** True if `com.google.android.gms` appeared in the report's UID table. */
        val gmsUidFound: Boolean = false,
        /** False when the input did not look like a `batterystats -c` report (empty or refused). */
        val recognized: Boolean = true,
    ) {
        val isQuiet: Boolean get() = totalMs < QUIET_THRESHOLD_MS
    }

    const val TOP_TAGS = 3

    /** An area below this share of the total is a crumb and is only counted. */
    private const val MIN_SHARE = 0.03

    fun unpack(text: String): Result = unpack(text.lineSequence())

    fun unpack(lines: Sequence<String>): Result {
        var recognized = false
        var onBatteryMs: Long? = null
        val gmsUids = HashSet<Int>()
        val buckets = EnumMap<Area, Bucket>(Area::class.java)
        // Only holds entries if a wl line somehow appeared before 9,0,i,uid (synthetic inputs).
        val pendingByUid = HashMap<Int, MutableList<ParsedWakelock>>()

        fun record(entry: ParsedWakelock, fromGms: Boolean) {
            val owner = foreignOwner(entry.tag)
            val area = if (owner != null) Area.APP_JOBS else classify(entry.tag)
            val b = buckets.getOrPut(area) { Bucket() }
            if (fromGms) b.fromGmsMs += entry.partialMs else b.fromSystemMs += entry.partialMs
            b.acquireCount += entry.partialCount
            if (owner != null) b.packageMs[owner] = (b.packageMs[owner] ?: 0L) + entry.partialMs
            if (entry.tag.isNotEmpty()) {
                b.rawTagMs[entry.tag] = (b.rawTagMs[entry.tag] ?: 0L) + entry.partialMs
            } else {
                b.unnamedCount++
            }
        }

        for (line in lines) {
            if (!line.startsWith("9,")) continue
            val f = line.split(',')
            if (f.size < 5) continue
            val uid = f[1].toIntOrNull() ?: continue
            when (f[2]) {
                "i" -> {
                    recognized = true
                    // 9,0,i,uid,<uid>,<package>
                    if (f[3] == "uid" && f.size >= 6) {
                        val mappedUid = f[4].toIntOrNull() ?: continue
                        val pkg = f[5].trim().removeSurrounding("\"")
                        if (pkg == GMS_PACKAGE) {
                            gmsUids.add(mappedUid)
                            pendingByUid.remove(mappedUid)?.forEach { record(it, fromGms = true) }
                        }
                    }
                }
                "l" -> {
                    recognized = true
                    when {
                        // 9,0,l,bt,<start count>,<battery realtime ms>,...
                        uid == 0 && f[3] == "bt" && f.size >= 6 ->
                            onBatteryMs = f[5].toLongOrNull()?.takeIf { it >= 0L }
                        // 9,<uid>,l,wl,<name>,<full ms>,f,...,<partial ms>,p,<partial count>,...
                        f[3] == "wl" -> {
                            when {
                                uid == SYSTEM_UID -> parseWakelock(f)?.let { record(it, fromGms = false) }
                                uid in gmsUids -> parseWakelock(f)?.let { record(it, fromGms = true) }
                                gmsUids.isEmpty() -> parseWakelock(f)?.let {
                                    pendingByUid.getOrPut(uid) { ArrayList() }.add(it)
                                }
                            }
                        }
                    }
                }
            }
        }

        val summaries = ArrayList<AreaSummary>()
        var gmsTotal = 0L
        var systemTotal = 0L
        for ((area, b) in buckets) {
            val ms = b.fromGmsMs + b.fromSystemMs
            if (ms <= 0L) continue
            gmsTotal += b.fromGmsMs
            systemTotal += b.fromSystemMs
            val tags = b.rawTagMs.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            val top = tags.firstOrNull()
            summaries += AreaSummary(
                area = area,
                wakelockMs = ms,
                tagCount = b.rawTagMs.size + b.unnamedCount,
                acquireCount = b.acquireCount,
                fromGmsMs = b.fromGmsMs,
                fromSystemMs = b.fromSystemMs,
                topRawTag = top?.key,
                topRawTagMs = top?.value ?: 0L,
                // Two tags can read the same once shortened (the same task under two prefixes).
                topTags = tags.groupBy({ shortTag(it.key) }, { it.value }).map { (name, ms) -> TagTime(name, ms.sum()) }
                    .sortedByDescending { it.ms }.take(TOP_TAGS),
                packages = b.packageMs.entries.sortedByDescending { it.value }.map { it.key },
            )
        }
        summaries.sortWith(compareByDescending<AreaSummary> { it.wakelockMs }.thenBy { it.area.ordinal })
        return Result(
            areas = summaries,
            totalMs = gmsTotal + systemTotal,
            gmsMs = gmsTotal,
            systemMs = systemTotal,
            onBatteryMs = onBatteryMs,
            gmsUidFound = gmsUids.isNotEmpty(),
            recognized = recognized,
        )
    }

    /**
     * The areas worth a row, or an empty list when the total is below [minTotalMs]. An area under
     * [MIN_SHARE] of the total is left to "and N smaller areas".
     */
    fun significantAreas(result: Result, minTotalMs: Long = QUIET_THRESHOLD_MS): List<AreaSummary> =
        if (result.totalMs < minTotalMs) emptyList() else result.areas.filter { it.wakelockMs >= result.totalMs * MIN_SHARE }

    // "*job*/<package>/<class>" and "*gms_scheduler*/<package>/<class>" name the package that asked for the work.
    private val SCHEDULED = Regex("""^\*(?:job|gms_scheduler)\*/([A-Za-z0-9_.]+)/(.+)$""")
    private val OWN_PACKAGES = setOf("android", GMS_PACKAGE, "com.google.android.gsf")

    /** The package behind a job that is neither Android's nor Google Play Services' own; null for everything else. */
    internal fun foreignOwner(tag: String): String? =
        SCHEDULED.find(tag)?.groupValues?.get(1)?.takeIf { it !in OWN_PACKAGES && !it.startsWith("com.android.") }

    private val ADDRESS = Regex("""[^\s/]+@[^\s/]+""")

    // A sync tag ends in the account name ("*sync*/contacts/com.google/jane@example.com"). That is nobody's
    // business on a screenshot, so it is cut off before the tag is kept anywhere.
    internal fun withoutAccount(tag: String): String =
        (if (tag.startsWith("*sync*/")) tag.split('/').take(3).joinToString("/") else tag).replace(ADDRESS, "…")

    // "*job*/android/com.android.server.pm.DynamicCodeLoggingService" reads as "DynamicCodeLoggingService".
    internal fun shortTag(tag: String): String {
        val cls = SCHEDULED.find(tag)?.groupValues?.get(2) ?: return tag
        return cls.substringAfterLast('.').ifBlank { tag }
    }

    // Google names many scheduled tasks "...GcmTaskService"; that is their scheduler, not a push message.
    private val TASK_SUFFIX = Regex("""\.?gcm_?task(?:_?service)?""", RegexOption.IGNORE_CASE)

    /** Classifies a raw wakelock tag into a human area; unknown tags stay in [Area.OTHER]. */
    fun classify(tag: String): Area {
        // For a scheduled task only the class says what it does; the package would match "gms" or "android" words.
        val work = (SCHEDULED.find(tag)?.groupValues?.get(2) ?: tag).replace(TASK_SUFFIX, "")
        if (work.isBlank()) return Area.OTHER
        val lower = work.lowercase(Locale.ROOT)
        val tokens = tokenize(work)
        return when {
            isDoze(lower) -> Area.DOZE
            isSecurity(lower, tokens) -> Area.SECURITY
            isLocation(lower, tokens) -> Area.LOCATION
            isNearby(lower, tokens) -> Area.NEARBY
            isMessaging(lower, tokens) -> Area.MESSAGING
            isBackup(lower, tokens) -> Area.BACKUP
            isTelephony(lower, tokens) -> Area.TELEPHONY
            isDiagnostics(lower, tokens) -> Area.DIAGNOSTICS
            isSync(lower, tokens) -> Area.SYNC
            isAudioMedia(lower) -> Area.AUDIO_MEDIA
            else -> Area.OTHER
        }
    }

    private fun isDoze(lower: String): Boolean = "deviceidle" in lower || "anymotion" in lower

    private fun isSecurity(lower: String, tokens: Set<String>): Boolean =
        "safetynet" in lower ||
            "droidguard" in lower ||
            "integrity" in lower ||
            "potokens" in lower ||
            "playprotect" in lower ||
            "snet" in tokens

    private fun isDiagnostics(lower: String, tokens: Set<String>): Boolean =
        "clearcut" in lower ||
            "qosuploader" in lower ||
            "phenotype" in lower ||
            "chimera" in lower ||
            "dropbox" in lower ||
            "stats" in tokens

    private fun isLocation(lower: String, tokens: Set<String>): Boolean =
        "nlp" in lower ||
            "flp" in lower ||
            "location" in lower ||
            "geofence" in lower ||
            "gnss" in lower ||
            "gps" in lower ||
            "contextmanager" in lower ||
            "context_manager" in lower ||
            "activity_recognition" in lower ||
            "activityrecognition" in lower ||
            "fused" in tokens ||
            "ulr" in tokens

    private fun isNearby(lower: String, tokens: Set<String>): Boolean =
        "nearby" in lower ||
            "fastpair" in lower ||
            "fast_pair" in lower ||
            "wearable" in lower ||
            "bluetooth" in lower ||
            "quickshare" in lower ||
            "quick_share" in lower ||
            "crossdevice" in lower ||
            "cross_device" in lower ||
            "ble" in tokens ||
            "cast" in tokens ||
            "uwb" in tokens

    private fun isMessaging(lower: String, tokens: Set<String>): Boolean =
        "gcm" in lower ||
            "fcm" in lower ||
            "c2dm" in lower ||
            "messaging" in lower ||
            "wakeful" in lower ||
            "push" in tokens

    private fun isBackup(lower: String, tokens: Set<String>): Boolean =
        "backup" in lower ||
            "dexopt" in lower ||
            "bg-dexopt" in lower ||
            "restore" in lower ||
            "systemupdate" in lower ||
            "system_update" in lower ||
            "appupdate" in lower ||
            "fota" in lower ||
            "ota" in tokens

    private fun isSync(lower: String, tokens: Set<String>): Boolean =
        "syncloop" in lower ||
            "*sync*" in lower ||
            "photos" in lower ||
            "contacts" in lower ||
            "calendar" in lower ||
            "accounts" in lower ||
            "checkin" in lower ||
            "sync" in tokens ||
            "drive" in tokens ||
            "account" in tokens

    private fun isTelephony(lower: String, tokens: Set<String>): Boolean =
        "telephony" in lower ||
            "radio" in lower ||
            "modem" in lower ||
            "cellular" in lower ||
            "ims" in tokens ||
            ("phone" in tokens && "window" !in tokens) || // PhoneWindowManager is the power key
            tokens.any { it == "ril" || it == "rilj" || it == "rild" || it.endsWith("ril") }

    private fun isAudioMedia(lower: String): Boolean =
        "audio" in lower ||
            "media" in lower ||
            "soundtrigger" in lower ||
            "sound_trigger" in lower

    private val TOKEN_SPLIT = Regex("[^a-zA-Z0-9]+|(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

    private fun tokenize(tag: String): Set<String> =
        TOKEN_SPLIT.split(tag).mapNotNull { part ->
            part.lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
        }.toHashSet()

    private class Bucket {
        var fromGmsMs: Long = 0L
        var fromSystemMs: Long = 0L
        var acquireCount: Long = 0L
        var unnamedCount: Int = 0
        val rawTagMs = HashMap<String, Long>()
        val packageMs = HashMap<String, Long>()
    }

    private data class ParsedWakelock(val tag: String, val partialMs: Long, val partialCount: Long)

    private fun parseWakelock(f: List<String>): ParsedWakelock? {
        val p = f.lastIndexOf("p")
        if (p <= 5) return null
        val partialMs = f[p - 1].toLongOrNull() ?: return null
        if (partialMs <= 0L) return null
        val partialCount = f.getOrNull(p + 1)?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
        val fIdx = findFullMarker(f, p)
        val rawTag = if (fIdx != null && fIdx >= 6) {
            f.subList(4, fIdx - 1).joinToString(",")
        } else {
            f[4]
        }.trim().removeSurrounding("\"")
        return ParsedWakelock(withoutAccount(rawTag), partialMs, partialCount)
    }

    /** Finds the `"f"` marker before [p] whose predecessor is a numeric full-wakelock duration. */
    private fun findFullMarker(f: List<String>, p: Int): Int? {
        for (i in p - 2 downTo 6) {
            if (f[i] == "f" && f[i - 1].toLongOrNull() != null) return i
        }
        return null
    }
}

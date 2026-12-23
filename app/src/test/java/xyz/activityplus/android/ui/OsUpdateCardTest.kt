package xyz.activityplus.android.ui

import org.junit.After
import org.junit.Before
import org.junit.Test
import xyz.activityplus.android.R
import xyz.activityplus.android.core.Format
import xyz.activityplus.android.core.OsUpdate.BuildInfo
import xyz.activityplus.android.core.OsUpdate.Delta
import xyz.activityplus.android.core.OsUpdate.Event
import xyz.activityplus.android.core.OsUpdate.Kind
import xyz.activityplus.android.core.OsUpdate.Metric
import xyz.activityplus.android.core.OsUpdate.Verdict
import xyz.activityplus.android.data.OsUpdateLoader
import xyz.activityplus.android.ui.screens.OsUpdateContent
import java.util.Locale

/** "Since the OS update" card in every state a user can meet. */
class OsUpdateCardTest : CardTest() {

    private val build = BuildInfo(
        fingerprint = "google/husky/husky:15/AP2A.241005.015/123456:user/release-keys",
        release = "15",
        securityPatch = "2026-10-05",
        buildId = "AP2A.241005.015",
        playSystemCode = 351012000L,
    )

    private val eventTime = 1_791_633_600_000L // 2026-10-10T12:00:00Z

    private fun event(kind: Kind, oldVal: String? = null, newVal: String = "2026-10-05") = Event(
        timeMillis = eventTime,
        kind = kind,
        oldValue = oldVal,
        newValue = newVal,
        fingerprint = build.fingerprint,
        release = build.release,
        securityPatch = build.securityPatch,
        buildId = build.buildId,
    )

    @Before fun setLocale() { Format.locale = Locale.US }
    @After fun resetLocale() { Format.locale = null }

    @Test fun loadingShowsTitleAndLoadingNote() {
        show { OsUpdateContent(loaded = null) }
        shown(str(R.string.osu_title))
        shown(str(R.string.loading))
    }

    @Test fun watchingShowsCurrentVersionPatchAndQuietNote() {
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, verdict = null)) }
        shown(str(R.string.osu_title))
        shown(str(R.string.osu_current_label))
        shown(str(R.string.osu_current_version_patch, "15", "Oct 5, 2026"))
        shown(str(R.string.osu_watching))
    }

    @Test fun settlingShowsUpdateTitleAndThreeDaySettlingNote() {
        val e = event(Kind.ANDROID_VERSION, oldVal = "14", newVal = "15")
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.Settling(e, daysSince = 1))) }
        shown(str(R.string.osu_title))
        shown(str(R.string.osu_kind_android_from, "14", "15"))
        shown(str(R.string.osu_settling))
        absent(str(R.string.osu_no_change))
    }

    @Test fun tooLittleBeforeShowsBaselineNote() {
        val e = event(Kind.SECURITY_PATCH, oldVal = "2026-09-05", newVal = "2026-10-05")
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.TooLittleBefore(e, beforeDays = 2))) }
        shown(str(R.string.osu_kind_patch, "Oct 5, 2026"))
        shown(str(R.string.osu_too_little_before, 2))
    }

    @Test fun comparedWithNoDeltasSaysNoClearChangeAndHonestNote() {
        val e = event(Kind.SYSTEM_BUILD, oldVal = "AP2A.241005.014", newVal = "AP2A.241005.015")
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.Compared(e, beforeDays = 7, afterDays = 5, deltas = emptyList(), steady = listOf(Metric.SCREEN_POWER)))) }
        shown(str(R.string.osu_kind_build, "AP2A.241005.015"))
        shown(str(R.string.osu_days_compared, 7, 5))
        shown(str(R.string.osu_no_change))
        shown(str(R.string.osu_steady, str(R.string.osu_metric_screen_power)))
        shown(str(R.string.osu_note))
    }

    @Test fun comparedWithDeltasListsBeforeAfterValuesAndHonestNote() {
        val e = event(Kind.PLAY_SYSTEM, oldVal = "350912000", newVal = "351012000")
        val deltas = listOf(
            Delta(Metric.SCREEN_POWER, before = 1500.0, after = 2100.0, worse = true),
            Delta(Metric.NIGHT_DEEP_SLEEP, before = 0.91, after = 0.74, worse = true),
            Delta(Metric.NIGHT_DRAIN, before = 1.4, after = 0.7, worse = false),
            Delta(Metric.HEAT_THROTTLE, before = 2.0, after = 14.0, worse = true),
        )
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.Compared(e, beforeDays = 6, afterDays = 4, deltas = deltas, steady = emptyList()))) }
        shown(str(R.string.osu_kind_play))
        shown(str(R.string.osu_days_compared, 6, 4))
        shown(str(R.string.osu_metric_screen_power))
        shown("1.50 W → 2.10 W")
        shown(str(R.string.osu_metric_night_deep))
        shown("91 % → 74 %")
        shown(str(R.string.osu_metric_night_drain))
        shown("1.4 %/h → 0.7 %/h")
        shown(str(R.string.osu_metric_heat))
        shown("2 min/d → 14 min/d")
        shown(str(R.string.osu_note))
        absent(str(R.string.osu_no_change))
    }

    @Test fun tooLittleAfterClaimsNothing() {
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.TooLittleAfter(event(Kind.SECURITY_PATCH)))) }
        shown(str(R.string.osu_too_little_after))
        absent(str(R.string.osu_no_change))
    }

    @Test fun aBareFingerprintChangeShowsTheBuildNumber() {
        show { OsUpdateContent(OsUpdateLoader.Loaded(build, Verdict.Settling(event(Kind.SYSTEM_BUILD, newVal = build.fingerprint), 1))) }
        shown(str(R.string.osu_kind_build, "AP2A.241005.015"))
        absent("release-keys")
    }
}

package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UnusualTest {
    private val days = (1..10).map { "2026-12-%02d".format(it) }
    private val mb = 1_000_000.0

    @Test fun daysWithoutARowCountAsZeroButOnlyFromTheFirstUseOn() {
        val u = Unusual.usual(
            mapOf(
                "often" to days.associateWith { 50 * mb },
                // Installed on the 6th: five days known, two of them without use.
                "later" to mapOf(days[5] to 30 * mb, days[7] to 20 * mb, days[9] to 10 * mb),
                "tooNew" to mapOf(days[8] to 30 * mb, days[9] to 30 * mb),
            ),
            days.toSet(),
        )
        assertEquals(Unusual.Usual(50 * mb, 50 * mb, 10), u["often"])
        assertEquals(Unusual.Usual(10 * mb, 30 * mb, 5), u["later"])
        assertNull("two days say nothing about what is normal", u["tooNew"])
    }

    @Test fun aRowOnAnUnmeasuredDayIsIgnored() {
        val u = Unusual.usual(mapOf("a" to (days.associateWith { 5 * mb } + ("2026-12-11" to 900 * mb))), days.toSet())
        assertEquals(5 * mb, u.getValue("a").max, 0.0)
    }

    @Test fun dataHasToBeLargeFarAboveNormalAndANewRecord() {
        val usual = Unusual.Usual(median = 100 * mb, max = 400 * mb, days = 10)
        assertNull("large, but it happened before", Unusual.data(390_000_000, usual))
        assertEquals(5.0, Unusual.data(500_000_000, usual)!!.factor!!, 1e-9)
        assertNull("a record, but small", Unusual.data(250_000_000, Unusual.Usual(1 * mb, 2 * mb, 10)))
        assertNull("a record, but not far above normal", Unusual.data(500_000_000, Unusual.Usual(300 * mb, 400 * mb, 10)))
        assertNull("nothing known", Unusual.data(5_000_000_000, null))
    }

    @Test fun noAbsurdFactorWhenANormalDayIsNextToNothing() {
        val hit = Unusual.data(900_000_000, Unusual.Usual(0.0, 2 * mb, 10))
        assertNotNull(hit)
        assertNull(hit!!.factor)
    }

    @Test fun aWeeklyDownloadIsNotNewsEveryWeek() {
        val sundays = days.associateWith { d -> if (d == days[2]) 800 * mb else 0.0 }
        val usual = Unusual.usual(mapOf("podcasts" to sundays), days.toSet()).getValue("podcasts")
        assertNull(Unusual.data(780_000_000, usual))
    }

    @Test fun screenTimeNeedsAnHour() {
        val usual = Unusual.Usual(median = 600.0, max = 900.0, days = 7)
        assertNull(Unusual.screen(3_000, usual))
        assertEquals(12.0, Unusual.screen(7_200, usual)!!.factor!!, 1e-9)
    }
}

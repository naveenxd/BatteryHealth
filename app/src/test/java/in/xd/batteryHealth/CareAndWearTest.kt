package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CareAndWearTest {
    private val dayMs = 86_400_000L

    private fun localTime(dayOffset: Int, hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return cal.timeInMillis
    }

    private fun session(
        start: Long,
        durationMs: Long,
        startLevel: Int = 25,
        endLevel: Int = 80,
        maxTemp: Double = 33.0
    ) = ChargeSession(
        start = start,
        end = start + durationMs,
        startLevel = startLevel,
        endLevel = endLevel,
        startMah = 1000,
        endMah = 3500,
        peakW = 20.0,
        sumW = 20.0,
        nW = 1,
        maxTemp = maxTemp,
        plug = 1
    )

    @Test
    fun careScoreRequiresThreeRecentSessions() {
        val now = localTime(0, 12)
        val two = listOf(
            session(localTime(-2, 10), 3_600_000L),
            session(localTime(-1, 10), 3_600_000L)
        )
        val old = session(now - 20L * dayMs, 3_600_000L)
        val res = Calc.careScoreCore(two + old, fullMsLast7Days = 0L, now = now)
        assertNull(res.score)
        assertEquals(2, res.sessionsCount)
        assertEquals("Not enough data", res.label)
    }

    @Test
    fun careScoreGivesPerfectScoreForHealthyHabits() {
        val now = localTime(0, 20)
        val sessions = listOf(
            session(localTime(-3, 14), 40 * 60_000L, startLevel = 25, endLevel = 80, maxTemp = 34.0),
            session(localTime(-2, 15), 45 * 60_000L, startLevel = 30, endLevel = 85, maxTemp = 35.0),
            session(localTime(-1, 16), 35 * 60_000L, startLevel = 22, endLevel = 80, maxTemp = 33.0)
        )
        val res = Calc.careScoreCore(sessions, fullMsLast7Days = -500L, now = now)
        assertEquals(100, res.score)
        assertEquals("Great Habits", res.label)
        assertEquals(5, res.habits.size)
        assertEquals(4, res.habits.count { it.detail.contains("3 charges") })
        assertTrue(res.habits[1].detail.contains("0.0 h/day"))
    }

    @Test
    fun careScoreDoesNotFlagLongDaytimeChargeAsOvernight() {
        val now = localTime(0, 20)
        val sessions = listOf(
            // 10:00 -> 14:00 (4h) is daytime, not overnight
            session(localTime(-3, 10), 4 * 3_600_000L, startLevel = 25, endLevel = 80, maxTemp = 33.0),
            session(localTime(-2, 11), 4 * 3_600_000L, startLevel = 25, endLevel = 80, maxTemp = 33.0),
            session(localTime(-1, 12), 4 * 3_600_000L, startLevel = 25, endLevel = 80, maxTemp = 33.0)
        )
        val res = Calc.careScoreCore(sessions, fullMsLast7Days = 0L, now = now)
        assertEquals(100, res.score)
    }

    @Test
    fun careScorePenalizesHeatFullOvernightAndCapsTimeAt100() {
        val now = localTime(0, 18)
        val sessions = listOf(
            // 23:00 -> 06:00 (7h) spans 01:00..04:59 overnight window
            session(localTime(-3, 23), 7 * 3_600_000L, startLevel = 5, endLevel = 100, maxTemp = 42.0),
            session(localTime(-2, 23), 7 * 3_600_000L, startLevel = 8, endLevel = 100, maxTemp = 41.0),
            session(localTime(-1, 23), 7 * 3_600_000L, startLevel = 10, endLevel = 99, maxTemp = 40.5)
        )
        // Massive fullMs should cap penalty at 25 points (total deduction = 100 -> score 0).
        val res = Calc.careScoreCore(sessions, fullMsLast7Days = 100 * 3_600_000L, now = now)
        assertEquals(0, res.score)
        assertEquals("Hard On The Battery", res.label)
    }

    @Test
    fun wearEstimateHandlesUnavailableAndCycleBasedPaths() {
        assertFalse(Calc.wearEstimate(null, 50, emptyList()).available)
        assertFalse(Calc.wearEstimate(95.0, 10, emptyList()).available)

        val cyc = Calc.wearEstimate(90.0, 100, emptyList())
        assertTrue(cyc.available)
        assertTrue(cyc.cycleBased)
        assertEquals(10.0, cyc.lostPer100!!, 0.01)
        assertEquals(100.0, cyc.cyclesTo80!!, 0.01)
    }

    @Test
    fun wearEstimateUsesRegressionOnlyForDecliningTrendOverTwoWeeks() {
        val t0 = localTime(-30, 10)
        val declining = listOf(
            Reading(t0, 5000),
            Reading(t0 + 15L * dayMs, 4900),
            Reading(t0 + 30L * dayMs, 4800)
        )
        val est = Calc.wearEstimate(96.0, cycles = null, readings = declining)
        assertTrue(est.available)
        assertFalse(est.cycleBased)
        assertNotNull(est.lostPerMonth)
        assertEquals(4.0, est.lostPerMonth!!, 0.1)
        assertEquals(4.0, est.monthsTo80!!, 0.2)

        val flat = listOf(
            Reading(t0, 5000),
            Reading(t0 + 15L * dayMs, 5000),
            Reading(t0 + 30L * dayMs, 5020)
        )
        assertFalse(Calc.wearEstimate(96.0, cycles = null, readings = flat).available)
    }
}

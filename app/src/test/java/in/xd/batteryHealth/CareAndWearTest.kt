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

    @Test
    fun careInsightsPicksCleanestAndBiggestDrag() {
        val score = CareScore(
            score = 72,
            label = "Good Habits",
            sessionsCount = 5,
            habits = listOf(
                Habit("Charging To 100%", 25.0, 25.0, "ok"),
                Habit("Heat While Charging", 8.0, 20.0, "hot"),
                Habit("Starting At 10% Or Less", 12.0, 15.0, "some")
            )
        )
        val insights = Calc.careInsights(score)
        assertEquals("Charging To 100%", insights.cleanest?.name)
        assertEquals("Heat While Charging", insights.biggestDrag?.name)
    }

    @Test
    fun detectChargingThrottleRequiresSustainedPostPeakDrop() {
        val throttled = listOf(
            Sample(1_000L, 40, 20.0, 34.0, 2000),
            Sample(2_000L, 50, 40.0, 38.0, 2500),
            Sample(3_000L, 65, 22.0, 41.0, 3250),
            Sample(4_000L, 70, 20.0, 41.0, 3500)
        )
        val tp = Calc.detectChargingThrottle(throttled)
        assertNotNull(tp)
        assertEquals(65, tp!!.level)
        assertEquals(40.0, tp.fromW, 0.01)

        val blipOnly = listOf(
            Sample(1_000L, 40, 20.0, 34.0, 2000),
            Sample(2_000L, 50, 40.0, 37.0, 2500),
            Sample(3_000L, 55, 20.0, 37.0, 2750),
            Sample(4_000L, 60, 36.0, 37.0, 3000)
        )
        assertEquals(null, Calc.detectChargingThrottle(blipOnly))
    }

    @Test
    fun dualCellHintDetectsManualMismatchAndHalfPackCapacity() {
        val highVolt = Snapshot(
            level = 50, status = 2, plug = 1, voltageMv = 7800, tempC = 32.0,
            counterMah = 2500, currentMa = 2000.0, rawCurrentUa = 2_000_000L,
            technology = "Li-ion", healthFlag = 2, capacityMah = 5000,
            chip = ChipInfo(), cells = 1, ts = 1000L, etaPhoneMs = null
        )
        assertNotNull(Calc.dualCellHint(highVolt, manualCells = 1))
        assertEquals(null, Calc.dualCellHint(highVolt, manualCells = 0))

        val halfPack = highVolt.copy(voltageMv = 3900, chip = ChipInfo(designMah = 2500))
        assertNotNull(Calc.dualCellHint(halfPack, manualCells = 0))
        assertEquals(null, Calc.dualCellHint(halfPack, manualCells = 2))
    }
}

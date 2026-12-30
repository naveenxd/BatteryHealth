package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyComparisonTest {
    private val dayMs = 86_400_000L
    private val now = 100L * dayMs

    private fun chargeAt(endMs: Long) = ChargeSession(
        start = endMs - 3_600_000L, end = endMs, startLevel = 20, endLevel = 80,
        startMah = 1000, endMah = 4000, peakW = 30.0, sumW = 30.0, nW = 1, maxTemp = 34.0, plug = 1
    )

    private fun drainAt(endMs: Long, screenOnMs: Long) = DischargeRecord(
        start = endMs - 14_400_000L, end = endMs, startLevel = 90, endLevel = 40,
        screenOnMs = screenOnMs, screenOffMs = 3_600_000L, deepSleepMs = 1_800_000L,
        totalMs = 14_400_000L, fullUnplug = false
    )

    private fun nightAt(endMs: Long, rate: Double) = NightRecord(
        start = endMs - 28_800_000L, end = endMs, startLevel = 80, endLevel = 76,
        usedMah = 200, rate = rate, wakeChecks = 0, deepSleepPct = 90.0, createdAt = endMs
    )

    @Test
    fun computesDeltasWhenBothWeeksHaveData() {
        val sessions = listOf(
            chargeAt(now - 1 * dayMs),
            chargeAt(now - 2 * dayMs),
            chargeAt(now - 3 * dayMs),
            chargeAt(now - 9 * dayMs)
        )
        val discharges = listOf(
            drainAt(now - 1 * dayMs, 3_600_000L * 4),
            drainAt(now - 10 * dayMs, 3_600_000L * 3)
        )
        val nights = listOf(
            nightAt(now - 2 * dayMs, 0.6),
            nightAt(now - 10 * dayMs, 0.9)
        )
        val cmp = computeWeeklyComparison(sessions, discharges, nights, nowMs = now)
        assertTrue(cmp.hasAnyData)
        assertEquals(3, cmp.chargeCount)
        assertEquals(2, cmp.chargeDeltaCount)
        assertEquals(3_600_000L * 4, cmp.avgScreenOnMs)
        assertEquals(3_600_000L, cmp.sotDeltaMs)
        assertEquals(0.6, cmp.avgNightRate!!, 0.001)
        assertEquals(-0.3, cmp.nightDeltaRate!!, 0.001)
    }

    @Test
    fun omitsDeltasWhenPreviousWeekIsEmpty() {
        val cmp = computeWeeklyComparison(
            sessions = listOf(chargeAt(now - dayMs)),
            discharges = listOf(drainAt(now - dayMs, 7_200_000L)),
            nights = listOf(nightAt(now - dayMs, 0.7)),
            nowMs = now
        )
        assertTrue(cmp.hasAnyData)
        assertNull(cmp.chargeDeltaCount)
        assertNull(cmp.sotDeltaMs)
        assertNull(cmp.nightDeltaRate)
    }

    @Test
    fun returnsEmptyWhenNoRecordsInRange() {
        val cmp = computeWeeklyComparison(emptyList(), emptyList(), emptyList(), nowMs = now)
        assertFalse(cmp.hasAnyData)
        assertEquals(0, cmp.chargeCount)
        assertNull(cmp.avgScreenOnMs)
        assertNull(cmp.avgNightRate)
    }

    @Test
    fun summarizeChargersComparesTwoOrMoreDistinctTags() {
        val fast = chargeAt(now - dayMs).copy(tag = "65W GaN", peakW = 50.0, maxTemp = 40.0)
        val cool = chargeAt(now - 2 * dayMs).copy(tag = "18W", peakW = 18.0, maxTemp = 33.0)
        assertNull(summarizeChargers(listOf(fast)))

        val cmp = summarizeChargers(listOf(fast, cool))
        assertEquals("65W GaN", cmp?.fastest?.tag)
        assertEquals("18W", cmp?.coolest?.tag)
    }
}

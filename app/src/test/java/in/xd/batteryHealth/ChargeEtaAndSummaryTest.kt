package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ChargeEtaAndSummaryTest {
    private fun snap(
        level: Int? = 50,
        currentMa: Double? = 2500.0,
        voltageMv: Int? = 4200,
        ts: Long = 10_000_000L
    ) = Snapshot(
        level = level,
        status = 2,
        plug = 1,
        voltageMv = voltageMv,
        tempC = 32.0,
        counterMah = 2500,
        currentMa = currentMa,
        rawCurrentUa = currentMa?.times(1000)?.toLong(),
        technology = "Li-ion",
        healthFlag = 2,
        capacityMah = 5000,
        chip = ChipInfo(),
        cells = 1,
        ts = ts,
        etaPhoneMs = null
    )

    private fun monthTs(year: Int, month: Int, day: Int, hour: Int): Long = Calendar.getInstance().apply {
        set(year, month, day, hour, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun chargeEtaHandlesNullLevelAndTargetReached() {
        assertNull(Calc.chargeEtaMs(snap(level = null), null, target = 100))
        assertEquals(0L, Calc.chargeEtaMs(snap(level = 90), null, target = 80))
    }

    @Test
    fun chargeEtaEstimatesFromCurrentAndSlowsDuringTaper() {
        val midEta = Calc.chargeEtaMs(snap(level = 50, currentMa = 2500.0), null, target = 70, capacityMah = 5000)
        val highEta = Calc.chargeEtaMs(snap(level = 80, currentMa = 2500.0), null, target = 100, capacityMah = 5000)
        assertNotNull(midEta)
        assertNotNull(highEta)
        assertTrue("Expected taper region (80->100) to take longer than 50->70", highEta!! > midEta!!)
    }

    @Test
    fun chargeEtaUsesSessionSampleRateWhenAvailable() {
        val base = 10_000_000L
        val samples = listOf(
            Sample(base - 120_000L, 50, 12.0, 32.0, 2500),
            Sample(base, 54, 12.0, 32.0, 2700) // 2% per min
        )
        val session = ChargeSession(
            start = base - 120_000L, end = base,
            startLevel = 50, endLevel = 54,
            startMah = 2500, endMah = 2700,
            peakW = 12.0, sumW = 12.0, nW = 1, maxTemp = 32.0, plug = 1,
            samples = samples
        )
        // 54 -> 64 (9.5 weighted pct at 2%/min = ~4.75 min)
        val eta = Calc.chargeEtaMs(snap(level = 54, ts = base), session, target = 64, capacityMah = 5000)
        assertNotNull(eta)
        assertEquals(285_000.0, eta!!.toDouble(), 5_000.0)
    }

    @Test
    fun monthlySummariesGroupNewestFirstAndComputeWeightedTemp() {
        val novStart = monthTs(2026, Calendar.NOVEMBER, 10, 12)
        val decStart = monthTs(2026, Calendar.DECEMBER, 5, 12)
        val sNov = ChargeSession(
            start = novStart, end = novStart + 1_200_000L,
            startLevel = 20, endLevel = 80, startMah = 1000, endMah = 4000,
            peakW = 20.0, sumW = 20.0, nW = 1, maxTemp = 36.0, plug = 1,
            samples = listOf(
                Sample(novStart, 20, 15.0, 30.0, 1000),
                Sample(novStart + 600_000L, 85, 15.0, 36.0, 4250)
            )
        )
        val sDec = ChargeSession(
            start = decStart, end = decStart + 1_800_000L,
            startLevel = 30, endLevel = 75, startMah = 1500, endMah = 3750,
            peakW = 15.0, sumW = 15.0, nW = 1, maxTemp = 34.0, plug = 1
        )
        val rows = Calc.monthlySummaries(listOf(sNov, sDec), targetLevel = 80)
        assertEquals(2, rows.size)
        assertEquals(3750 - 1500, rows[0].addedMah) // Dec first
        assertEquals(3000, rows[1].addedMah)        // Nov second
        assertEquals(36.0, rows[1].avgTempC!!, 0.01)
        assertEquals(600_000L, rows[1].highMs)
    }

    @Test
    fun avgBatteryLifeHoursIgnoresTinyDrops() {
        val t0 = 10_000_000L
        val first = ChargeSession(t0, t0 + 60_000L, 20, 90, 1000, 4500, 15.0, 15.0, 1, 33.0, 1)
        val second = ChargeSession(t0 + 60_000L + 5L * 3_600_000L, t0 + 6L * 3_600_000L, 65, 90, 3250, 4500, 15.0, 15.0, 1, 33.0, 1)
        val tinyGap = ChargeSession(t0 + 7L * 3_600_000L, t0 + 8L * 3_600_000L, 88, 90, 4400, 4500, 15.0, 15.0, 1, 33.0, 1)
        // Only gap between first (90) and second (65) qualifies: 5h for 25% drop -> 20h full life.
        val avg = Calc.avgBatteryLifeHours(listOf(first, second, tinyGap))
        assertNotNull(avg)
        assertEquals(20.0, avg!!, 0.05)
    }

    @Test
    fun heatInfoRespectsTemperatureAndThermalStatus() {
        assertEquals("Normal", Calc.heatInfo(30.0, 0).first)
        assertEquals("Slightly Warm", Calc.heatInfo(38.5, 0).first)
        assertEquals("Warm", Calc.heatInfo(40.0, 0).first)
        assertEquals("Hot", Calc.heatInfo(30.0, 3).first)
        assertEquals("Too Hot", Calc.heatInfo(46.0, 0).first)
    }
}

package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthModelTest {
    private fun snapshot(
        level: Int? = 80,
        counterMah: Int? = 4000,
        capacityMah: Int? = 5000,
        chip: ChipInfo = ChipInfo(),
        status: Int = 3,
        plug: Int = 0
    ) = Snapshot(
        level = level,
        status = status,
        plug = plug,
        voltageMv = 4000,
        tempC = 28.0,
        counterMah = counterMah,
        currentMa = 500.0,
        rawCurrentUa = 500_000L,
        technology = "Li-ion",
        healthFlag = 2,
        capacityMah = capacityMah,
        chip = chip,
        cells = 1,
        ts = 1_000_000L,
        etaPhoneMs = null
    )

    private fun sessionWithCapacity(end: Long, startLevel: Int, endLevel: Int, capMah: Int): ChargeSession {
        val span = endLevel - startLevel
        // ((lastBoundaryUah - firstBoundaryUah) / 10.0) / span == capMah
        val deltaUah = capMah.toLong() * span * 10L
        return ChargeSession(
            start = end - 3_600_000L,
            end = end,
            startLevel = startLevel,
            endLevel = endLevel,
            startMah = 1000,
            endMah = 1000 + capMah * span / 100,
            peakW = 18.0,
            sumW = 18.0,
            nW = 1,
            maxTemp = 34.0,
            plug = 1,
            firstBoundary = startLevel,
            firstBoundaryUah = 500_000L,
            lastBoundary = endLevel,
            lastBoundaryUah = 500_000L + deltaUah
        )
    }

    @Test
    fun pluralFormatsSingularAndPluralProperly() {
        assertEquals("0 readings", Calc.plural(0, "reading"))
        assertEquals("1 reading", Calc.plural(1, "reading"))
        assertEquals("2 readings", Calc.plural(2, "reading"))
        assertEquals("1 match", Calc.plural(1, "match", "matches"))
        assertEquals("3 matches", Calc.plural(3, "match", "matches"))
    }

    @Test
    fun weightedMedianCapacityFiltersOutliersAndInvalidValues() {
        val s1 = sessionWithCapacity(10_000L, 20, 90, 4800) // span 70
        val s2 = sessionWithCapacity(20_000L, 30, 90, 4820) // span 60
        val outlier = sessionWithCapacity(30_000L, 50, 80, 6200) // >6% off
        val res = Calc.weightedMedianCapacity(listOf(s1, s2, outlier))
        assertNotNull(res)
        assertEquals(2, res!!.second)
        assertEquals(4809.2, res.first, 1.0)
    }

    @Test
    fun weightedMedianCapacityReturnsNullWhenEmpty() {
        assertNull(Calc.weightedMedianCapacity(emptyList()))
    }

    @Test
    fun computeHealthWeightsMethodsAndExcludesDirectOutliers() {
        val s = snapshot(chip = ChipInfo(fullMah = 4800))
        val readings = listOf(Reading(1_000L, 4780), Reading(2_000L, 4820))
        val goodSession = sessionWithCapacity(3_000L, 20, 80, 4790)
        // Discharge test far below chip reading (>6% off) should be excluded.
        val badDischarge = CapResult(4_000L, 100, 20, 3200, 4000, 5.0, 3200)

        val result = Calc.computeHealth(s, readings, listOf(goodSession), listOf(badDischarge))
        assertNotNull(result.healthPct)
        assertEquals(1, result.excludedCount)
        assertEquals(4, result.methods.size)
        assertFalse(result.methods.first { it.name == "Discharge Test" }.included)
        assertEquals("High Confidence", result.confidence)
        assertEquals(95.9, result.healthPct!!, 0.3)
    }

    @Test
    fun computeHealthUsesChipSohWhenFullMahMissing() {
        val s = snapshot(capacityMah = 5000, chip = ChipInfo(fullMah = null, soh = 92.0))
        val result = Calc.computeHealth(s, emptyList(), emptyList(), emptyList())
        assertEquals(92.0, result.healthPct!!, 0.01)
        assertEquals(4600.0, result.capacityMah!!, 0.01)
        assertEquals("Low Confidence · 1 Method", result.confidence)
    }

    @Test
    fun computeHealthFallsBackToDirectEstimateAndTooLow() {
        val fullSnap = snapshot(level = 100, counterMah = 4750, capacityMah = 5000)
        val direct = Calc.computeHealth(fullSnap, emptyList(), emptyList(), emptyList())
        assertTrue(direct.direct)
        assertEquals(95.0, direct.healthPct!!, 0.01)

        val midSnap = snapshot(level = 60, counterMah = 2850, capacityMah = 5000)
        val est = Calc.computeHealth(midSnap, emptyList(), emptyList(), emptyList())
        assertTrue(est.estimate)
        assertEquals(95.0, est.healthPct!!, 0.05)

        val lowSnap = snapshot(level = 30, counterMah = 1400, capacityMah = 5000)
        val low = Calc.computeHealth(lowSnap, emptyList(), emptyList(), emptyList())
        assertTrue(low.tooLow)
        assertNull(low.healthPct)
    }

    @Test
    fun normalizeVoltageMvHandlesMvUvAndRejectsRawVoltsOrCorruptValues() {
        assertNull(BatteryReader.normalizeVoltageMv(null))
        assertNull(BatteryReader.normalizeVoltageMv(0L))
        assertNull(BatteryReader.normalizeVoltageMv(-4000L))
        // realme RMX3867 Android 16 reports raw Volts (3) instead of millivolts
        assertNull(BatteryReader.normalizeVoltageMv(3L))
        assertNull(BatteryReader.normalizeVoltageMv(4L))
        assertNull(BatteryReader.normalizeVoltageMv(999L))
        assertEquals(3850, BatteryReader.normalizeVoltageMv(3850L))
        assertEquals(8400, BatteryReader.normalizeVoltageMv(8400L))
        assertEquals(3850, BatteryReader.normalizeVoltageMv(3_850_000L))
        assertNull(BatteryReader.normalizeVoltageMv(20_000_000L))
    }

    @Test
    fun healthBadgeAvoidsLikeNewOnSinglePartialEstimate() {
        val partialSession = sessionWithCapacity(50_000L, 20, 63, 5293)
        val preliminary = Calc.computeHealth(snapshot(level = 42, counterMah = 2004, capacityMah = 5000), emptyList(), listOf(partialSession), emptyList())
        assertFalse(Calc.hasDirectHealthMethod(preliminary))
        assertEquals("Preliminary", Calc.healthBadge(preliminary))

        val directChip = Calc.computeHealth(snapshot(capacityMah = 5000, chip = ChipInfo(soh = 92.0)), emptyList(), emptyList(), emptyList())
        assertTrue(Calc.hasDirectHealthMethod(directChip))
        assertEquals("Like New", Calc.healthBadge(directChip))

        val degraded = Calc.computeHealth(snapshot(level = 100, counterMah = 3800, capacityMah = 5000), emptyList(), emptyList(), emptyList())
        assertEquals("Degraded", Calc.healthBadge(degraded))

        val tooLow = Calc.computeHealth(snapshot(level = 30, counterMah = 1400, capacityMah = 5000), emptyList(), emptyList(), emptyList())
        assertEquals("Below 50%", Calc.healthBadge(tooLow))

        val disagree = Calc.computeHealth(
            snapshot(capacityMah = 5000),
            emptyList(),
            listOf(sessionWithCapacity(10_000L, 20, 80, 5000)),
            listOf(CapResult(20_000L, 100, 20, 3200, 4000, 5.0, 3200))
        )
        assertEquals("Mixed", Calc.healthBadge(disagree))
    }

    @Test
    fun outlierReadingTimestampsFlagsEntriesOverSixPercentFromMedian() {
        val readings = listOf(
            Reading(1_000L, 4800),
            Reading(2_000L, 4820),
            Reading(3_000L, 4790),
            Reading(4_000L, 5350) // >6% above ~4810 median
        )
        assertEquals(setOf(4_000L), Calc.outlierReadingTimestamps(readings))
        assertTrue(Calc.outlierReadingTimestamps(readings.take(2)).isEmpty())
    }
}

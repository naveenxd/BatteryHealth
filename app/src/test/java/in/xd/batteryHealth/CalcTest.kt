package `in`.xd.batteryHealth

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CalcTest {
    @After
    fun resetUnits() {
        Calc.useFahrenheit = false
    }

    @Test
    fun formatDurationHandlesZeroAndCompositeRanges() {
        assertEquals("0 m", Calc.fmtDuration(0L))
        assertEquals("0 m", Calc.fmtDuration(-5_000L))
        assertEquals("45 m", Calc.fmtDuration(45L * 60_000L))
        assertEquals("2 h", Calc.fmtDuration(120L * 60_000L))
        assertEquals("1 h 25 m", Calc.fmtDuration(85L * 60_000L))
    }

    @Test
    fun formatDurationCompactHandlesSubMinuteAndHours() {
        assertEquals("0h 0m", Calc.fmtDurationCompact(0L))
        assertEquals("0h 0m", Calc.fmtDurationCompact(30_000L))
        assertEquals("18m", Calc.fmtDurationCompact(18L * 60_000L))
        assertEquals("3h", Calc.fmtDurationCompact(180L * 60_000L))
        assertEquals("2h 12m", Calc.fmtDurationCompact(132L * 60_000L))
    }

    @Test
    fun chargingSpeedLabelsCoverAllThresholds() {
        assertEquals("Very Slow", Calc.chargingSpeedLabel(0.5))
        assertEquals("Slow", Calc.chargingSpeedLabel(5.0))
        assertEquals("Standard", Calc.chargingSpeedLabel(12.0))
        assertEquals("Fast", Calc.chargingSpeedLabel(25.0))
        assertEquals("Very Fast", Calc.chargingSpeedLabel(45.0))
        assertEquals("Super Fast", Calc.chargingSpeedLabel(65.0))
    }

    @Test
    fun temperatureConversionAndFormattingRespectUnitFlag() {
        assertEquals(25.0, Calc.toDisplayTemp(25.0, fahrenheit = false), 0.001)
        assertEquals(77.0, Calc.toDisplayTemp(25.0, fahrenheit = true), 0.001)
        assertEquals("°C", Calc.tempUnit(fahrenheit = false))
        assertEquals("°F", Calc.tempUnit(fahrenheit = true))

        Calc.useFahrenheit = false
        assertEquals("40°C", Calc.fmtTempThreshold(40))
        assertEquals("35.0°C", Calc.fmtTemp(35.0))
        assertEquals("Not available", Calc.fmtTemp(null))
        assertEquals("—", Calc.fmtTempShort(null))

        Calc.useFahrenheit = true
        assertEquals("104°F", Calc.fmtTempThreshold(40))
        assertEquals("95.0°F", Calc.fmtTemp(35.0))
        assertEquals("95.0°F", Calc.fmtTempShort(35.0))
        assertEquals("95.0", Calc.fmtTempValue(35.0))
    }

    @Test
    fun medianHandlesEmptyOddAndEvenLists() {
        assertEquals(0.0, Calc.median(emptyList()), 0.0001)
        assertEquals(10.0, Calc.median(listOf(30.0, 10.0, 5.0)), 0.0001)
        assertEquals(15.0, Calc.median(listOf(10.0, 20.0, 30.0, 5.0)), 0.0001)
    }

    @Test
    fun weightedMedianRejectsOutliersAndEmptySessions() {
        assertNull(Calc.weightedMedianCapacity(emptyList()))
        val sessions = listOf(
            // 20->90% (+70%), endMah-startMah = 3500 => capacityMah = 5000
            ChargeSession(start = 1000, end = 5000, startLevel = 20, endLevel = 90, startMah = 1000, endMah = 4500, peakW = 30.0, sumW = 200.0, nW = 10, maxTemp = 36.0, plug = 1),
            // 15->95% (+80%), endMah-startMah = 4040 => capacityMah = 5050
            ChargeSession(start = 6000, end = 9000, startLevel = 15, endLevel = 95, startMah = 750, endMah = 4790, peakW = 30.0, sumW = 200.0, nW = 10, maxTemp = 36.0, plug = 1),
            // Outlier via boundary tracking: span 20%, delta = 1_800_000 uAh => 9000 mAh
            ChargeSession(
                start = 10000, end = 12000, startLevel = 50, endLevel = 70, startMah = 2500, endMah = 4300,
                peakW = 12.0, sumW = 100.0, nW = 10, maxTemp = 33.0, plug = 2,
                firstBoundary = 50, firstBoundaryUah = 1_000_000L, lastBoundary = 70, lastBoundaryUah = 2_800_000L
            ),
        )
        val result = Calc.weightedMedianCapacity(sessions)!!
        assertEquals(5025.0, result.first, 60.0)
        assertEquals(2, result.second)
    }

    @Test
    fun fmtRelativeDayTimeHandlesYearBoundary() {
        val dec31 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, 22, 15, 0) }.timeInMillis
        val jan1 = Calendar.getInstance().apply { set(2027, Calendar.JANUARY, 1, 9, 0, 0) }.timeInMillis
        val dec30 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 30, 14, 30, 0) }.timeInMillis

        assertTrue(Calc.fmtRelativeDayTime(jan1, nowMs = jan1).startsWith("Today,"))
        assertTrue(Calc.fmtRelativeDayTime(dec31, nowMs = jan1).startsWith("Yesterday,"))
        assertTrue(Calc.fmtRelativeDayTime(dec30, nowMs = jan1).startsWith("30 Dec,"))
    }

    @Test
    fun resolveCurrentMaPreventsDualCellMicroAmpSpikes() {
        // Trickle dip below 100,000 uA on a dual-cell tablet (~4.4 V x 2): must NOT read as 426.8 W.
        val implausibleTrickle = BatteryReader.resolveCurrentMa(
            raw = 48_500, voltageMv = 4400, cells = 2,
            forceMicro = false, autoMicro = false, inverted = false
        )
        assertEquals(48.5, implausibleTrickle, 0.01)

        // Once autoMicro latches after seeing >100,000 uA, low trickle readings stay scaled in mA.
        val latchedLow = BatteryReader.resolveCurrentMa(
            raw = 12_000, voltageMv = 4400, cells = 2,
            forceMicro = false, autoMicro = true, inverted = false
        )
        assertEquals(12.0, latchedLow, 0.01)

        // Normal >100,000 uA charging current scales to mA cleanly.
        assertEquals(487.0, BatteryReader.resolveCurrentMa(487_000, 4400, 2, false, false, false), 0.01)

        // Genuine mA device stays unscaled.
        assertEquals(1200.0, BatteryReader.resolveCurrentMa(1200, 4300, 1, false, false, false), 0.01)

        // Sign inversion applies after scaling.
        assertEquals(-487.0, BatteryReader.resolveCurrentMa(487_000, 4400, 2, false, false, true), 0.01)
    }

    @Test
    fun estimateVoltageMvHandlesTruncatedVoltDrivers() {
        assertEquals(4184, BatteryReader.estimateVoltageMv(rawVoltage = 4, level = 97, charging = false))
        assertEquals(4000, BatteryReader.estimateVoltageMv(rawVoltage = 4, level = 11, charging = true))
        assertEquals(4350, BatteryReader.estimateVoltageMv(rawVoltage = 4, level = 100, charging = true))
        assertEquals(3925, BatteryReader.estimateVoltageMv(rawVoltage = 3, level = 50, charging = false))
        assertNull(BatteryReader.estimateVoltageMv(rawVoltage = 0, level = 50, charging = false))
        assertNull(BatteryReader.estimateVoltageMv(rawVoltage = -1, level = 50, charging = false))
        assertNull(BatteryReader.estimateVoltageMv(rawVoltage = 4200, level = 50, charging = false))
    }

    @Test
    fun snapshotUsesEstimatedVoltageWithoutFakingRealVoltage() {
        val estMv = BatteryReader.estimateVoltageMv(rawVoltage = 4, level = 50, charging = true)
        val snap = Snapshot(
            level = 50, status = 2, plug = 1, voltageMv = null, tempC = 35.0,
            counterMah = 2500, currentMa = 4000.0, rawCurrentUa = 4000L,
            technology = "Li-ion", healthFlag = 2, capacityMah = 5000, chip = ChipInfo(),
            cells = 1, ts = 1000L, etaPhoneMs = null, rawVoltage = 4,
            estimatedVoltageMv = estMv
        )
        assertNull(snap.voltageMv)
        assertTrue(snap.powerIsEstimated)
        assertEquals(4.05 * 4.0, snap.powerW!!, 0.05)

        val missing = snap.copy(estimatedVoltageMv = null)
        assertNull(missing.powerW)
    }

    @Test
    fun normalizeVoltageHandlesMicroCentiDeciAndDualCell() {
        assertEquals(4200, BatteryReader.normalizeVoltageMv(4_200_000L))
        assertEquals(8400, BatteryReader.normalizeVoltageMv(8_400_000L))
        assertEquals(4200, BatteryReader.normalizeVoltageMv(4200L))
        assertEquals(4200, BatteryReader.normalizeVoltageMv(420L))
        assertEquals(8400, BatteryReader.normalizeVoltageMv(840L))
        assertEquals(4200, BatteryReader.normalizeVoltageMv(42L))
        assertEquals(8400, BatteryReader.normalizeVoltageMv(84L))
        assertNull(BatteryReader.normalizeVoltageMv(4L))
        assertNull(BatteryReader.normalizeVoltageMv(8L))
        assertNull(BatteryReader.normalizeVoltageMv(0L))
        assertEquals(4184, BatteryReader.estimateVoltageMv(rawVoltage = 8, level = 97, charging = false))
        assertEquals(3925, BatteryReader.estimateVoltageMv(rawVoltage = 7, level = 50, charging = false))
    }

    @Test
    fun normalizeTempAndCpuTempAndChargeCounterRejectCorruptScales() {
        assertEquals(35.4, BatteryReader.normalizeTempC(354L)!!, 0.01)
        assertEquals(35.4, BatteryReader.normalizeTempC(35_400L)!!, 0.01)
        assertNull(BatteryReader.normalizeTempC(Int.MIN_VALUE.toLong()))

        assertEquals(45.0, BatteryReader.normalizeCpuTempC(450.0)!!, 0.01)
        assertEquals(52.3, BatteryReader.normalizeCpuTempC(52_300.0)!!, 0.01)
        assertEquals(48.0, BatteryReader.normalizeCpuTempC(48.0)!!, 0.01)
        assertNull(BatteryReader.normalizeCpuTempC(0.0))

        assertEquals(4_430_000L, BatteryReader.normalizeChargeCounterUah(4_430_000L, 97))
        assertEquals(4_430_000L, BatteryReader.normalizeChargeCounterUah(4_430L, 97))
        assertNull(BatteryReader.normalizeChargeCounterUah(4_430_000_000L, 97))
        assertNull(BatteryReader.normalizeChargeCounterUah(0L, 50))
    }

    @Test
    fun resolveCurrentMaCatchesSingleCellAndDischargeMicroAmps() {
        // 48,500 uA on a single-cell 3.8 V phone must NOT read as 184 W.
        assertEquals(48.5, BatteryReader.resolveCurrentMa(48_500, 3800, 1, false, false, false, charging = true), 0.01)
        // 15,000 uA while discharging on a 3.9 V phone (~58 W as mA) must scale to 15 mA.
        assertEquals(15.0, BatteryReader.resolveCurrentMa(15_000, 3900, 1, false, false, false, charging = false), 0.01)
    }
}

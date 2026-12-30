package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V2ModelsTest {
    @Test
    fun oemPowerGuideMatchesMajorBrands() {
        assertTrue(OemPowerGuide.guideFor("realme").brandTitle.contains("ColorOS"))
        assertTrue(OemPowerGuide.guideFor("Xiaomi").brandTitle.contains("HyperOS"))
        assertTrue(OemPowerGuide.guideFor("Samsung").brandTitle.contains("One UI"))
        assertTrue(OemPowerGuide.guideFor("vivo").brandTitle.contains("Funtouch"))
        assertTrue(OemPowerGuide.guideFor("Google").brandTitle.contains("Pixel"))
        assertTrue(OemPowerGuide.guideFor("UnknownOEM").steps.isNotEmpty())
    }

    @Test
    fun computeMonitorHealthEstimatesUptimeFromKillGaps() {
        val hr = 3_600_000L
        val now = 20L * hr
        val events = listOf(
            MonitorEvent(0L, "start"),
            MonitorEvent(10L * hr, "system_kill"),
            MonitorEvent(12L * hr, "start") // 2h downtime out of 20h = 90%
        )
        val summary = OemPowerGuide.computeMonitorHealth(events, nowMs = now)
        assertEquals(1, summary.killCount7d)
        assertEquals(10L * hr, summary.lastKillTs)
        assertEquals(90.0, summary.uptimePct!!, 0.5)
    }

    @Test
    fun appDrainAnalyzerComputesEfficiencyAndAggregatesDailyLatest() {
        val stats = AdvancedStats(
            apps = listOf(AppUse("com.vid.app", "Video", 500.0)),
            wakelocks = emptyList(),
            totalMah = 1000.0,
            screenMah = 600.0,
            timestamp = 1_000_000L,
            source = "Live via Shizuku"
        )
        val eff = AppDrainAnalyzer.mergeAppEfficiency(stats, mapOf("com.vid.app" to 3_600_000L), ratedMah = 5000)
        assertEquals(10.0, eff.first().activePctPerHr!!, 0.01)

        val day = 86_400_000L
        val snaps = listOf(
            AppDrainSnapshot(day + 1000L, "ADB", 1000.0, listOf(AppUse("com.a", "A", 100.0))),
            AppDrainSnapshot(day + 5000L, "ADB", 1200.0, listOf(AppUse("com.a", "A", 200.0))), // same day -> replaces 100
            AppDrainSnapshot(2 * day + 1000L, "ADB", 900.0, listOf(AppUse("com.a", "A", 150.0)))
        )
        val agg = AppDrainAnalyzer.aggregateSnapshots(snaps, windowMs = 7L * day, nowMs = 3L * day)
        assertEquals(350.0, agg.first().mah, 0.01)
    }

    @Test
    fun computeHealthProjectionCalculatesCoolerGain() {
        val wear = Calc.WearEstimate(available = true, cycleBased = false, lostPerMonth = 1.0, monthsTo80 = 10.0)
        val hotSessions = listOf(
            ChargeSession(0, 1000, 20, 80, 1000, 4000, 45.0, 45.0, 1, maxTemp = 45.0, plug = 1)
        )
        val proj = computeHealthProjection(healthPct = 90.0, wear = wear, sessions = hotSessions)
        assertNotNull(proj)
        assertTrue(proj!!.monthsGained > 1.0)
        assertTrue(proj.coolerLostPerMonth < proj.currentLostPerMonth)
        assertEquals(13, proj.currentPoints.size)
    }

    @Test
    fun interpolateCurveByPctAveragesSameLevelPoints() {
        val samples = listOf(
            Sample(1000, 20, 30.0, 32.0, 1000),
            Sample(2000, 20, 40.0, 34.0, 1050),
            Sample(3000, 21, 38.0, 35.0, 1100)
        )
        val pts = interpolateCurveByPct(samples, tempMode = false)
        assertEquals(2, pts.size)
        assertEquals(35.0, pts[0].second, 0.01)
        assertNull(computeHealthProjection(null, Calc.WearEstimate(false), emptyList()))
    }
}

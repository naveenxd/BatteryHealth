package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCsvTest {
    @Test
    fun csvCellEscapesQuotesCommasNewlinesAndFormulas() {
        assertEquals("65W GaN", BackupManager.csvCell("65W GaN"))
        assertEquals("\"Fast, GaN\"", BackupManager.csvCell("Fast, GaN"))
        assertEquals("\"He said \"\"hi\"\"\"", BackupManager.csvCell("He said \"hi\""))
        assertEquals("\"line1\nline2\"", BackupManager.csvCell("line1\nline2"))
        assertEquals("'=SUM(A1:A2)", BackupManager.csvCell("=SUM(A1:A2)"))
        assertEquals("-1.4", BackupManager.csvCell("-1.4"))
    }

    @Test
    fun buildSessionsCsvExportsHeaderAndSortedRows() {
        val sessions = listOf(
            ChargeSession(
                start = 1_700_000_000_000L,
                end = 1_700_001_800_000L,
                startLevel = 20,
                endLevel = 80,
                startMah = 1000,
                endMah = 4000,
                peakW = 45.2,
                sumW = 285.0,
                nW = 10,
                maxTemp = 36.4,
                plug = 1,
                tag = "65W, GaN"
            )
        )
        val lines = BackupManager.buildSessionsCsv(sessions).trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("date,start_time,end_time,duration_min"))
        assertTrue(lines[1].contains(",30.0,20,80,60,3000,28.50,45.20,36.4,AC,\"65W, GaN\",5000"))
    }

    @Test
    fun buildDischargesCsvComputesDrainRateAndHeader() {
        val discharges = listOf(
            DischargeRecord(
                start = 1_700_000_000_000L,
                end = 1_700_003_600_000L,
                startLevel = 90,
                endLevel = 80,
                screenOnMs = 1_800_000L,
                screenOffMs = 1_800_000L,
                deepSleepMs = 1_200_000L,
                totalMs = 3_600_000L,
                fullUnplug = true,
                usedMah = 520
            )
        )
        val lines = BackupManager.buildDischargesCsv(discharges).trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("avg_drain_pct_per_hr"))
        assertTrue(lines[1].contains(",60.0,90,80,10,520,30.0,30.0,20.0,true,10.00"))
    }

    @Test
    fun buildNightsCsvExportsDurationAndDeepSleep() {
        val nights = listOf(
            NightRecord(
                start = 1_700_000_000_000L,
                end = 1_700_028_800_000L,
                startLevel = 80,
                endLevel = 77,
                usedMah = 150,
                rate = 0.38,
                wakeChecks = 2,
                deepSleepPct = 88.5,
                createdAt = 1_700_028_900_000L
            )
        )
        val lines = BackupManager.buildNightsCsv(nights).trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("deep_sleep_pct,wake_checks"))
        assertTrue(lines[1].contains(",8.00,80,77,3,150,0.38,88.5,2"))
    }

    @Test
    fun buildReadingsCsvExportsHealthPercentAndHandlesMissingRatedCapacity() {
        val readings = listOf(
            Reading(ts = 1_700_000_000_000L, mah = 4650),
            Reading(ts = 1_700_086_400_000L, mah = 4600)
        )
        val lines = BackupManager.buildReadingsCsv(readings, originalMah = 5000).trim().lines()
        assertEquals(3, lines.size)
        assertEquals("date,time,capacity_mah,original_mah,health_pct", lines[0])
        assertTrue(lines[1].endsWith(",4600,5000,92.0"))
        assertTrue(lines[2].endsWith(",4650,5000,93.0"))

        val noRated = BackupManager.buildReadingsCsv(readings, originalMah = null).trim().lines()
        assertTrue(noRated[1].endsWith(",4600,,"))
    }
}

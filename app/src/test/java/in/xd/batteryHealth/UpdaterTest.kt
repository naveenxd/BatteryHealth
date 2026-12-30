package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun isNewerComparesSemverSegmentsProperly() {
        assertTrue(UpdaterLogic.isNewer("1.6.1", "1.6.2"))
        assertTrue(UpdaterLogic.isNewer("v1.6.1", "V1.7.0"))
        assertTrue(UpdaterLogic.isNewer("1.9.9", "2.0.0"))
        assertTrue(UpdaterLogic.isNewer("1.6", "1.6.1"))
        assertTrue(UpdaterLogic.isNewer("1.6.0", "1.6.1-rc1"))
        assertFalse(UpdaterLogic.isNewer("1.6.2", "1.6.2"))
        assertFalse(UpdaterLogic.isNewer("1.6.2", "1.6.1"))
        assertFalse(UpdaterLogic.isNewer("2.0.0", "1.99.99"))
    }

    @Test
    fun parseContentRangeTotalHandlesValidAndWildcardHeaders() {
        assertEquals(6359677L, UpdaterLogic.parseContentRangeTotal("bytes 1000-6359676/6359677"))
        assertEquals(500L, UpdaterLogic.parseContentRangeTotal("bytes */500"))
        assertEquals(-1L, UpdaterLogic.parseContentRangeTotal("bytes 0-99/*"))
        assertEquals(-1L, UpdaterLogic.parseContentRangeTotal("invalid"))
        assertEquals(-1L, UpdaterLogic.parseContentRangeTotal(null))
        assertEquals(-1L, UpdaterLogic.parseContentRangeTotal(""))
    }

    @Test
    fun formatBytesScalesAcrossUnits() {
        assertEquals("", UpdaterLogic.formatBytes(0L))
        assertEquals("", UpdaterLogic.formatBytes(-10L))
        assertEquals("512 B", UpdaterLogic.formatBytes(512L))
        assertEquals("2 KB", UpdaterLogic.formatBytes(2048L))
        assertEquals("6.0 MB", UpdaterLogic.formatBytes(6L * 1_048_576L))
    }

    @Test
    fun shouldAutoShowSheetRespectsSkipUntilNextRelease() {
        assertTrue(UpdaterLogic.shouldAutoShowSheet("1.7.0", "v1.8.0", "", false))
        assertFalse(UpdaterLogic.shouldAutoShowSheet("1.7.0", "v1.8.0", "v1.8.0", false))
        assertFalse(UpdaterLogic.shouldAutoShowSheet("1.7.0", "1.8.0", "V1.8.0", false))
        assertTrue(UpdaterLogic.shouldAutoShowSheet("1.7.0", "v2.0.0", "v1.8.0", false))
        assertTrue(UpdaterLogic.shouldAutoShowSheet("1.7.0", "v1.8.0", "v1.8.0", true))
        assertFalse(UpdaterLogic.shouldAutoShowSheet("1.8.0", "v1.8.0", "", false))
        assertFalse(UpdaterLogic.shouldAutoShowSheet("1.8.0", "v1.8.0", "", true))
    }
}

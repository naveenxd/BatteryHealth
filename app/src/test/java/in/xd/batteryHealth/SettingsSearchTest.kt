package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test
    fun blankQueryReturnsNoResults() {
        assertTrue(filterSettingsEntries("").isEmpty())
        assertTrue(filterSettingsEntries("   ").isEmpty())
    }

    @Test
    fun matchesByTitleSubtitleAndKeywords() {
        val shizuku = filterSettingsEntries("shizuku")
        assertEquals(listOf("advanced"), shizuku.map { it.route })

        val csv = filterSettingsEntries("csv backup")
        assertEquals(listOf("settings_maintenance"), csv.map { it.route })

        val fahrenheit = filterSettingsEntries("fahrenheit")
        assertEquals(listOf("settings_appearance_top"), fahrenheit.map { it.route })

        val font = filterSettingsEntries("system font")
        assertEquals(listOf("settings_appearance_top"), font.map { it.route })
    }

    @Test
    fun unknownQueryReturnsEmpty() {
        assertTrue(filterSettingsEntries("zzzz-nope").isEmpty())
    }

    @Test
    fun catalogEntriesAreUniqueAndWellFormed() {
        val entries = settingsSearchCatalog()
        assertEquals(entries.size, entries.map { it.title }.toSet().size)
        assertTrue(entries.all { it.title.isNotBlank() && it.subtitle.isNotBlank() && it.route.isNotBlank() })
    }

    @Test
    fun searchIsCaseInsensitiveAndMatchesMultipleTokens() {
        val matches = filterSettingsEntries("  SHIZUKU   DRAIN ")
        assertEquals(listOf("advanced"), matches.map { it.route })
    }
}

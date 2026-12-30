package `in`.xd.batteryHealth

data class OemGuide(
    val brandTitle: String,
    val steps: List<String>
)

data class MonitorHealthSummary(
    val uptimePct: Double?,
    val killCount7d: Int,
    val lastKillTs: Long?
)

/** Brand-specific background-restriction fixes & monitor uptime analytics for OEM ROMs. */
object OemPowerGuide {
    fun guideFor(manufacturer: String): OemGuide {
        val m = manufacturer.trim().lowercase()
        return when {
            m.contains("realme") || m.contains("oppo") || m.contains("oneplus") -> OemGuide(
                brandTitle = "ColorOS / realme UI / OxygenOS",
                steps = listOf(
                    "App info → Battery usage → Allow background activity.",
                    "Enable Allow foreground activity & disable Pause app activity if unused.",
                    "In Recent Apps, tap the menu on Battery Health and lock it."
                )
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemGuide(
                brandTitle = "HyperOS / MIUI",
                steps = listOf(
                    "App info → Battery saver → select No restrictions.",
                    "Enable Autostart / Background autostart for Battery Health.",
                    "Lock Battery Health in Recent Apps so cleaner sweeps skip it."
                )
            )
            m.contains("samsung") -> OemGuide(
                brandTitle = "One UI",
                steps = listOf(
                    "App info → Battery → select Unrestricted.",
                    "Device care → Battery → Background usage limits → Never auto sleeping apps → add Battery Health."
                )
            )
            m.contains("vivo") || m.contains("iqoo") -> OemGuide(
                brandTitle = "FuntouchOS / OriginOS",
                steps = listOf(
                    "App info → Battery → High background power usage (Unrestricted).",
                    "Allow Autostart and lock Battery Health in Recent Apps."
                )
            )
            m.contains("google") -> OemGuide(
                brandTitle = "Pixel / Stock Android",
                steps = listOf(
                    "App info → App battery usage → Allow background usage → Unrestricted."
                )
            )
            else -> OemGuide(
                brandTitle = "Android background settings",
                steps = listOf(
                    "App info → Battery → select Unrestricted.",
                    "Disable any manufacturer app-killer / battery-optimizer rules for Battery Health."
                )
            )
        }
    }

    fun computeMonitorHealth(
        events: List<MonitorEvent>,
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = 7L * 86_400_000L
    ): MonitorHealthSummary {
        val cutoff = nowMs - windowMs
        val recent = events.filter { it.ts in cutoff..nowMs }.sortedBy { it.ts }
        if (recent.isEmpty()) return MonitorHealthSummary(uptimePct = null, killCount7d = 0, lastKillTs = null)
        val kills = recent.filter { it.event == "system_kill" }
        // Approximate downtime from each recorded system_kill until the following start/boot event (capped at 12h per gap).
        var downMs = 0L
        kills.forEach { k ->
            val recoveredTs = recent.firstOrNull { it.ts > k.ts && (it.event == "start" || it.event == "boot") }?.ts ?: nowMs
            downMs += (recoveredTs - k.ts).coerceIn(0L, 12L * 3_600_000L)
        }
        val spanStart = maxOf(cutoff, recent.first().ts)
        val totalSpan = (nowMs - spanStart).coerceAtLeast(1L)
        val uptime = (((totalSpan - downMs).toDouble() / totalSpan) * 100.0).coerceIn(0.0, 100.0)
        return MonitorHealthSummary(
            uptimePct = uptime,
            killCount7d = kills.size,
            lastKillTs = kills.lastOrNull()?.ts
        )
    }
}

package `in`.xd.batteryHealth

import kotlin.math.roundToInt

data class HealthProjection(
    val currentLostPerMonth: Double,
    val coolerLostPerMonth: Double,
    val avgChargeTempC: Double?,
    val currentMonthsTo80: Double?,
    val coolerMonthsTo80: Double?,
    val monthsGained: Double,
    val currentPoints: List<Pair<Float, Float>>,
    val coolerPoints: List<Pair<Float, Float>>
)

/**
 * Conservative heat-aware ageing projection (model-based estimate):
 * compares current monthly wear slope against cooler charging (<37°C target).
 */
fun computeHealthProjection(
    healthPct: Double?,
    wear: Calc.WearEstimate,
    sessions: List<ChargeSession>,
    assumedCyclesPerDay: Double = 0.85,
    horizonMonths: Int = 24
): HealthProjection? {
    if (healthPct == null || !wear.available || healthPct <= 60.0) return null
    val baseLostPerMonth = when {
        wear.lostPerMonth != null && wear.lostPerMonth > 0.01 -> wear.lostPerMonth
        wear.lostPer100 != null && wear.lostPer100 > 0.01 -> (wear.lostPer100 / 100.0) * (assumedCyclesPerDay * 30.0)
        else -> return null
    }.coerceIn(0.05, 8.0)

    val temps = sessions.sortedByDescending { it.end }.take(20).map { it.maxTemp }.filter { it > 15.0 }
    val avgTemp = if (temps.isEmpty()) null else temps.average()

    // Conservative thermal factor: baseline 1.0× at 35°C, +3% wear pace per °C above 35°C (capped at 1.55×).
    val excessC = ((avgTemp ?: 35.0) - 35.0).coerceAtLeast(0.0)
    val currentTempFactor = (1.0 + excessC * 0.03).coerceIn(1.0, 1.55)
    val coolerTempFactor = 1.0
    val coolerLostPerMonth = (baseLostPerMonth * (coolerTempFactor / currentTempFactor)).coerceIn(0.05, baseLostPerMonth)

    val currentPts = ArrayList<Pair<Float, Float>>()
    val coolerPts = ArrayList<Pair<Float, Float>>()
    for (m in 0..horizonMonths step 2) {
        currentPts.add(m.toFloat() to (healthPct - baseLostPerMonth * m).coerceIn(60.0, 105.0).toFloat())
        coolerPts.add(m.toFloat() to (healthPct - coolerLostPerMonth * m).coerceIn(60.0, 105.0).toFloat())
    }
    val curTo80 = if (healthPct > 80.0) (healthPct - 80.0) / baseLostPerMonth else null
    val coolTo80 = if (healthPct > 80.0) (healthPct - 80.0) / coolerLostPerMonth else null
    val gained = if (curTo80 != null && coolTo80 != null) (coolTo80 - curTo80).coerceAtLeast(0.0) else 0.0

    return HealthProjection(
        currentLostPerMonth = baseLostPerMonth,
        coolerLostPerMonth = coolerLostPerMonth,
        avgChargeTempC = avgTemp,
        currentMonthsTo80 = curTo80,
        coolerMonthsTo80 = coolTo80,
        monthsGained = gained,
        currentPoints = currentPts,
        coolerPoints = coolerPts
    )
}

fun formatMonthsDuration(months: Double): String {
    val total = months.roundToInt().coerceAtLeast(1)
    return if (total >= 18) "${Calc.fmtNumber(total / 12.0, 1)} yr" else "$total mo"
}

package dev.x47dash

import kotlin.math.max
import kotlin.math.roundToInt

data class TripPlan(val oneWayKm: Float, val returnTrip: Boolean, val reservePercent: Int, val startedAtMillis: Long) {
    val totalKm get() = if (returnTrip) oneWayKm * 2 else oneWayKm
}

enum class TripLevel { Comfortable, Tight, Short }

data class TripStatus(
    val rodeKm: Float,
    val remainingKm: Float,
    val batteryPercent: Float,
    val neededPercent: Float,
    val sparePercent: Float,
    val keepUnderKmh: Int?,
    val level: TripLevel,
    val message: String,
)

object TripGuard {
    const val PLANNING_SPEED_KMH = 70.0
    private const val TIGHT_SPARE_PERCENT = 5f
    private val SPEEDS_FASTEST_FIRST = (120 downTo 40 step 5)

    fun percentFor(km: Double, kmh: Double, factor: Double, capacityWh: Double) =
        km * BatteryTracker.cruisingWhPerKm(kmh) * factor / capacityWh * 100

    /** Fastest steady speed that covers [km] using no more than [availablePercent]; null if even 40 km/h is too fast. */
    fun keepUnderKmh(km: Double, availablePercent: Double, factor: Double, capacityWh: Double): Int? =
        SPEEDS_FASTEST_FIRST.firstOrNull { kmh -> percentFor(km, kmh.toDouble(), factor, capacityWh) <= availablePercent }

    fun status(
        plan: TripPlan,
        rodeKm: Double,
        batteryPercent: Double,
        paceKmh: Double,
        factor: Double,
        capacityWh: Double,
        units: Units = Units(miles = false, currency = "₹"),
    ): TripStatus {
        val remaining = max(0.0, plan.totalKm - rodeKm)
        val needed = percentFor(remaining, paceKmh, factor, capacityWh)
        val spare = batteryPercent - needed - plan.reservePercent
        val keepUnder = keepUnderKmh(remaining, batteryPercent - plan.reservePercent, factor, capacityWh)
        val onWayOut = plan.returnTrip && rodeKm < plan.oneWayKm
        val level = when {
            remaining <= 0.0 -> TripLevel.Comfortable
            keepUnder == null -> TripLevel.Short
            spare < TIGHT_SPARE_PERCENT -> TripLevel.Tight
            else -> TripLevel.Comfortable
        }
        val message = when {
            remaining <= 0.0 -> "Trip distance reached."
            level == TripLevel.Short && onWayOut -> "Not enough battery for the way back. Charge at the destination before you return."
            level == TripLevel.Short -> "Not enough battery to finish. Find a charger before you go further."
            level == TripLevel.Tight -> "Tight. Keep under ${units.speed(keepUnder!!.toFloat())} to finish with ${plan.reservePercent}% left."
            else -> "On track, about ${spare.roundToInt()}% spare at ${units.speed(paceKmh.toFloat())}."
        }
        return TripStatus(
            rodeKm = rodeKm.toFloat(),
            remainingKm = remaining.toFloat(),
            batteryPercent = batteryPercent.toFloat(),
            neededPercent = needed.toFloat(),
            sparePercent = spare.toFloat(),
            keepUnderKmh = keepUnder,
            level = level,
            message = message,
        )
    }
}

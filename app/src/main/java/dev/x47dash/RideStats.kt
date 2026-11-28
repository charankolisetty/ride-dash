package dev.x47dash

import java.util.Calendar

data class PeriodTotals(val distanceMeters: Double, val rides: Int, val durationMillis: Long)

data class Best(val value: Float, val ride: RideRecord)

data class PersonalBests(
    val topSpeed: Best?,
    val zeroTo60: Best?,
    val zeroTo100: Best?,
    val maxLean: Best?,
    val maxBrakingG: Best?,
    val maxCorneringG: Best?,
)

object RideStats {
    // Street riding never gets past these, so larger readings are sensor noise from before the filters existed.
    private const val PLAUSIBLE_LEAN_DEGREES = 55f
    private const val PLAUSIBLE_G_FORCE = 1.5f

    fun totalsSince(rides: List<RideRecord>, sinceMillis: Long): PeriodTotals {
        val inPeriod = rides.filter { ride -> ride.startedAtMillis >= sinceMillis }
        return PeriodTotals(
            distanceMeters = inPeriod.sumOf { ride -> ride.distanceMeters },
            rides = inPeriod.size,
            durationMillis = inPeriod.sumOf { ride -> ride.durationMillis },
        )
    }

    fun startOfWeek(nowMillis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        if (timeInMillis > nowMillis) add(Calendar.WEEK_OF_YEAR, -1)
        startOfDay()
    }.timeInMillis

    fun startOfMonth(nowMillis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.DAY_OF_MONTH, 1)
        startOfDay()
    }.timeInMillis

    private fun Calendar.startOfDay() {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun bests(rides: List<RideRecord>): PersonalBests {
        fun highest(value: (RideRecord) -> Float?) =
            rides.mapNotNull { ride -> value(ride)?.let { found -> Best(found, ride) } }.maxByOrNull { best -> best.value }

        fun lowest(value: (RideRecord) -> Float?) =
            rides.mapNotNull { ride -> value(ride)?.let { found -> Best(found, ride) } }.minByOrNull { best -> best.value }

        return PersonalBests(
            topSpeed = highest { ride -> ride.topSpeedKmh.takeIf { speed -> speed > 0f } },
            zeroTo60 = lowest { ride -> ride.bestZeroTo60 },
            zeroTo100 = lowest { ride -> ride.bestZeroTo100 },
            maxLean = highest { ride ->
                maxOf(ride.maxLeanLeft, ride.maxLeanRight).takeIf { lean -> ride.phoneInHolder && lean in 0.5f..PLAUSIBLE_LEAN_DEGREES }
            },
            maxBrakingG = highest { ride -> ride.maxBrakingG?.takeIf { force -> force in 0.01f..PLAUSIBLE_G_FORCE } },
            maxCorneringG = highest { ride -> ride.maxCorneringG?.takeIf { force -> ride.phoneInHolder && force in 0.01f..PLAUSIBLE_G_FORCE } },
        )
    }
}

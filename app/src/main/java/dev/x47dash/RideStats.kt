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

data class MonthReport(
    val monthStartMillis: Long,
    val distanceKm: Double,
    val rides: Int,
    val ridingMillis: Long,
    val energyKwh: Double,
    val chargingSpend: Double,
    val co2SavedKg: Double,
)

object MonthlyReport {
    // ponytail: fixed comparison numbers, a typical 150 cc petrol bike and India's average grid; make them settings if riders ask.
    private const val PETROL_KM_PER_LITRE = 40.0
    private const val PETROL_KG_CO2_PER_LITRE = 2.31
    private const val GRID_KG_CO2_PER_KWH = 0.71

    fun co2SavedKg(distanceKm: Double, energyKwh: Double) =
        distanceKm / PETROL_KM_PER_LITRE * PETROL_KG_CO2_PER_LITRE - energyKwh * GRID_KG_CO2_PER_KWH

    fun build(rides: List<RideRecord>, charges: List<BatteryReading>, energyWh: (RideRecord) -> Double, capacityWh: Double): List<MonthReport> {
        val byMonth = rides.groupBy { ride -> RideStats.startOfMonth(ride.startedAtMillis) }
        return byMonth.toSortedMap(compareByDescending { start -> start }).map { (monthStart, monthRides) ->
            val nextMonth = RideStats.startOfMonth(monthStart + 32L * 24 * 3_600_000)
            val distanceKm = monthRides.sumOf { ride -> ride.distanceMeters } / 1000
            val energyKwh = monthRides.sumOf(energyWh) / 1000
            MonthReport(
                monthStartMillis = monthStart,
                distanceKm = distanceKm,
                rides = monthRides.size,
                ridingMillis = monthRides.sumOf { ride -> ride.durationMillis },
                energyKwh = energyKwh,
                chargingSpend = charges.filter { charge -> charge.atMillis in monthStart until nextMonth }.mapNotNull { charge -> charge.chargeCost(capacityWh) }.sum(),
                co2SavedKg = co2SavedKg(distanceKm, energyKwh),
            )
        }
    }
}

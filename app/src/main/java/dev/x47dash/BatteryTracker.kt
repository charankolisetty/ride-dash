package dev.x47dash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A battery % the rider read off the bike. [justCharged] marks the start of a charge cycle; for those, [charger],
 * [chargedFromPercent] and [pricePerUnit] describe the charge (no price at Supernova stations).
 */
data class BatteryReading(
    val atMillis: Long,
    val percent: Int,
    val justCharged: Boolean,
    val missedRide: Boolean,
    val charger: String? = null,
    val chargedFromPercent: Int? = null,
    val pricePerUnit: Float? = null,
) {
    fun chargeKwh(capacityWh: Double) = chargedFromPercent?.let { from -> capacityWh / 1000 * (percent - from).coerceAtLeast(0) / 100 }

    fun chargeCost(capacityWh: Double) = pricePerUnit?.let { price -> chargeKwh(capacityWh)?.times(price) }
}

data class BatteryEstimate(
    val percentNow: Float,
    val rangeKm: Float,
    val whPerKm: Float,
    val calibratedCycles: Int,
    val lastReading: BatteryReading,
    val factor: Double,
)

/** Battery % known at the moment the ride's modelled energy was [modelWhAtAnchor]; live estimates count down from here. */
data class BatteryAnchor(val percent: Float, val modelWhAtAnchor: Double, val factor: Double)

data class CalibrationResult(val factor: Double, val whPerKm: Double?, val cycles: Int)

object BatteryTracker {
    // ponytail: fixed physics guesses for an X47 with one rider; the per rider calibration factor absorbs the error.
    private const val ROLLING_RESISTANCE = 0.015
    private const val AIR_DENSITY = 1.18
    private const val DRIVE_EFFICIENCY = 0.85
    private const val ELECTRONICS_WATTS = 120.0
    private const val REGEN_RECOVERY = 0.4
    private const val FALLBACK_WH_PER_KM = 45.0
    private const val GRAVITY = 9.81
    private const val SMOOTHING_RADIUS = 2
    private const val MAX_LEARNING_GAP_MILLIS = 8 * 3_600_000L
    // ponytail: measured on one X47, 4% lost over 60 parked hours; make it a learned value if other bikes differ.
    const val PARKED_DRAIN_PERCENT_PER_DAY = 1.5

    private fun file(context: Context) = File(context.filesDir, "battery_log.json")

    private const val FALLBACK_CAPACITY_KWH = 10.3

    // ponytail: one shared bike for the physics, set from the rider's profile at start; pass it per call if bikes ever mix.
    @Volatile
    private var totalMassKg = 285.0

    @Volatile
    private var dragAreaM2 = 0.55

    fun useBike(bike: Bike) {
        totalMassKg = bike.massKg
        dragAreaM2 = bike.dragArea
    }

    fun capacityWh(context: Context) = (Bikes.current(context)?.batteryKwh ?: FALLBACK_CAPACITY_KWH) * 1000.0

    fun readings(context: Context): List<BatteryReading> = runCatching {
        val array = JSONArray(file(context).readText())
        (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            BatteryReading(
                atMillis = entry.getLong("atMillis"),
                percent = entry.getInt("percent"),
                justCharged = entry.getBoolean("justCharged"),
                missedRide = entry.optBoolean("missedRide"),
                charger = entry.optString("charger").ifEmpty { null },
                chargedFromPercent = if (entry.has("chargedFromPercent")) entry.getInt("chargedFromPercent") else null,
                pricePerUnit = if (entry.has("pricePerUnit")) entry.getDouble("pricePerUnit").toFloat() else null,
            )
        }.sortedBy { reading -> reading.atMillis }
    }.getOrDefault(emptyList())

    private fun save(context: Context, readings: List<BatteryReading>) {
        val array = JSONArray()
        readings.forEach { reading ->
            array.put(
                JSONObject()
                    .put("atMillis", reading.atMillis)
                    .put("percent", reading.percent)
                    .put("justCharged", reading.justCharged)
                    .put("missedRide", reading.missedRide)
                    .apply {
                        reading.charger?.let { charger -> put("charger", charger) }
                        reading.chargedFromPercent?.let { from -> put("chargedFromPercent", from) }
                        reading.pricePerUnit?.let { price -> put("pricePerUnit", price.toDouble()) }
                    }
            )
        }
        file(context).writeText(array.toString())
    }

    fun add(context: Context, vararg newReadings: BatteryReading) {
        save(context, readings(context) + newReadings)
        BatteryWidget.refresh(context)
    }

    fun delete(context: Context, atMillis: Long) = save(context, readings(context).filterNot { reading -> reading.atMillis == atMillis })

    private fun cruisingWatts(kmh: Double): Double {
        val metersPerSecond = kmh / 3.6
        val force = ROLLING_RESISTANCE * totalMassKg * GRAVITY + 0.5 * AIR_DENSITY * dragAreaM2 * metersPerSecond * metersPerSecond
        return force * metersPerSecond / DRIVE_EFFICIENCY
    }

    /** Physics estimate of the energy a ride used, in Wh, before calibration. */
    fun modelWh(ride: RideRecord): Double {
        val timed = if (ride.samples.size >= 2) {
            ride.samples.map { sample -> sample.secondsFromStart.toDouble() to sample.speedKmh.toDouble() }
        } else {
            ride.route.mapIndexedNotNull { index, point ->
                point.speedKmh?.let { speed -> (point.secondsFromStart ?: index.toFloat()).toDouble() to speed.toDouble() }
            }
        }
        if (timed.size < 2) return ride.distanceMeters / 1000 * FALLBACK_WH_PER_KM
        // GPS speed jitters, and every tiny rise would otherwise count as an acceleration.
        val speeds = timed.indices.map { index ->
            timed.subList((index - SMOOTHING_RADIUS).coerceAtLeast(0), (index + SMOOTHING_RADIUS + 1).coerceAtMost(timed.size))
                .map { (_, speed) -> speed }.average()
        }
        var energyJoules = 0.0
        var movingSeconds = 0.0
        for (index in 1 until timed.size) {
            val seconds = (timed[index].first - timed[index - 1].first).coerceIn(0.0, 5.0)
            movingSeconds += seconds
            energyJoules += stepJoules(speeds[index - 1], speeds[index], seconds)
        }
        val stillSeconds = (ride.durationMillis / 1000.0 - movingSeconds).coerceAtLeast(0.0)
        energyJoules += ELECTRONICS_WATTS * stillSeconds
        return energyJoules / 3600
    }

    /** Energy for one step between two smoothed speeds: holding speed, electronics, and speeding up less what regen wins back. */
    fun stepJoules(previousKmh: Double, kmh: Double, seconds: Double): Double {
        var joules = (cruisingWatts(kmh) + ELECTRONICS_WATTS) * seconds
        val before = previousKmh / 3.6
        val after = kmh / 3.6
        if (after > before) joules += 0.5 * totalMassKg * (after * after - before * before) / DRIVE_EFFICIENCY * (1 - REGEN_RECOVERY)
        return joules
    }

    fun cruisingWhPerKm(kmh: Double) = (cruisingWatts(kmh) + ELECTRONICS_WATTS) / kmh

    fun livePercent(anchor: BatteryAnchor, modelWhSoFar: Double, capacityWh: Double) =
        (anchor.percent - (modelWhSoFar - anchor.modelWhAtAnchor) * anchor.factor / capacityWh * 100).toFloat().coerceIn(0f, 100f)

    /** Battery lost sitting parked between two moments: the time not spent riding, at the bike's standby drain. */
    fun parkedDrainPercent(fromMillis: Long, toMillis: Long, rides: List<RideRecord>): Double {
        val ridingMillis = rides.sumOf { ride ->
            val start = maxOf(ride.startedAtMillis, fromMillis)
            val end = minOf(ride.startedAtMillis + ride.durationMillis, toMillis)
            (end - start).coerceAtLeast(0L)
        }
        val parkedMillis = (toMillis - fromMillis - ridingMillis).coerceAtLeast(0L)
        return parkedMillis / 86_400_000.0 * PARKED_DRAIN_PERCENT_PER_DAY
    }

    private fun straddles(ride: RideRecord, atMillis: Long) =
        atMillis > ride.startedAtMillis && atMillis < ride.startedAtMillis + ride.durationMillis

    /**
     * For each reading, what the app would have predicted from the reading before it, using only what it had learned
     * up to then. Null for readings that start a cycle or follow an unrecorded ride.
     */
    fun checks(context: Context, rides: List<RideRecord>): List<Pair<BatteryReading, Float?>> {
        val log = readings(context)
        return log.mapIndexed { index, reading ->
            val previous = log.getOrNull(index - 1)
            if (previous == null || reading.justCharged || reading.missedRide) return@mapIndexed reading to null
            if (rides.any { ride -> straddles(ride, previous.atMillis) || straddles(ride, reading.atMillis) }) return@mapIndexed reading to null
            val factor = calibrate(context, rides, log.subList(0, index)).factor
            val inBetween = rides.filter { ride -> ride.startedAtMillis in previous.atMillis until reading.atMillis }
            val expected = previous.percent - inBetween.sumOf { ride -> ridePercent(context, ride, factor).toDouble() } -
                parkedDrainPercent(previous.atMillis, reading.atMillis, inBetween)
            reading to expected.coerceIn(0.0, 100.0).toFloat()
        }
    }

    /** Compares each logged drop in battery % with the model's estimate for the rides in between. */
    fun calibrate(context: Context, rides: List<RideRecord>, log: List<BatteryReading> = readings(context)): CalibrationResult {
        val capacity = capacityWh(context)
        var actualWh = 0.0
        var modelledWh = 0.0
        var kilometres = 0.0
        var cycles = 0
        log.zipWithNext().forEach { (start, end) ->
            if (end.justCharged || end.missedRide || end.percent >= start.percent) return@forEach
            // Readings hours apart include the bike's parked drain, and a reading taken mid ride splits that ride's energy.
            if (end.atMillis - start.atMillis > MAX_LEARNING_GAP_MILLIS) return@forEach
            if (rides.any { ride -> straddles(ride, start.atMillis) || straddles(ride, end.atMillis) }) return@forEach
            val inBetween = rides.filter { ride -> ride.startedAtMillis in start.atMillis until end.atMillis }
            if (inBetween.isEmpty()) return@forEach
            actualWh += (start.percent - end.percent) / 100.0 * capacity
            modelledWh += inBetween.sumOf(::modelWh)
            kilometres += inBetween.sumOf { ride -> ride.distanceMeters } / 1000
            cycles++
        }
        if (cycles == 0 || modelledWh <= 0.0) return CalibrationResult(1.0, null, 0)
        return CalibrationResult((actualWh / modelledWh).coerceIn(0.5, 2.0), actualWh / kilometres, cycles)
    }

    fun ridePercent(context: Context, ride: RideRecord, factor: Double) =
        (modelWh(ride) * factor / capacityWh(context) * 100).toFloat()

    /** Battery now, from the latest reading minus the estimated use of every ride since. Null until one reading exists. */
    fun estimate(context: Context, rides: List<RideRecord>): BatteryEstimate? {
        val latest = readings(context).lastOrNull() ?: return null
        val calibration = calibrate(context, rides)
        val since = rides.filter { ride -> ride.startedAtMillis >= latest.atMillis }
        val usedPercent = since.sumOf { ride -> ridePercent(context, ride, calibration.factor).toDouble() }
        val parkedPercent = parkedDrainPercent(latest.atMillis, System.currentTimeMillis(), since)
        val percentNow = (latest.percent - usedPercent - parkedPercent).coerceIn(0.0, 100.0).toFloat()
        val whPerKm = calibration.whPerKm ?: personalModelWhPerKm(rides, calibration.factor)
        val rangeKm = (percentNow / 100 * capacityWh(context) / whPerKm).toFloat()
        return BatteryEstimate(percentNow, rangeKm, whPerKm.toFloat(), calibration.cycles, latest, calibration.factor)
    }

    private fun personalModelWhPerKm(rides: List<RideRecord>, factor: Double): Double {
        val recent = rides.take(10).filter { ride -> ride.distanceMeters > 500 }
        val kilometres = recent.sumOf { ride -> ride.distanceMeters } / 1000
        if (kilometres <= 0.0) return FALLBACK_WH_PER_KM * factor
        return recent.sumOf(::modelWh) * factor / kilometres
    }
}

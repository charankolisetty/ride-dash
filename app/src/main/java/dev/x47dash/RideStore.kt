package dev.x47dash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RoutePoint(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float?,
    val leanDegrees: Float? = null,
    val secondsFromStart: Float? = null,
)

/** One GPS fix on the ride timeline, stops included, with the speed the rider saw. */
data class SpeedSample(val secondsFromStart: Float, val speedKmh: Float, val leanDegrees: Float)

data class RideRecord(
    val startedAtMillis: Long,
    val durationMillis: Long,
    val distanceMeters: Double,
    val topSpeedKmh: Float,
    val maxLeanLeft: Float,
    val maxLeanRight: Float,
    val maxGForce: Float,
    val bestZeroTo60: Float?,
    val bestZeroTo100: Float?,
    val route: List<RoutePoint>,
    val movingMillis: Long? = null,
    val samples: List<SpeedSample> = emptyList(),
    val maxAccelerationG: Float? = null,
    val maxBrakingG: Float? = null,
    val maxCorneringG: Float? = null,
    /** Lean and cornering G come from the phone's gyroscope, so they only mean something when it was held to the bike. */
    val phoneInHolder: Boolean = false,
) {
    val stillMillis get() = movingMillis?.let { moving -> (durationMillis - moving).coerceAtLeast(0) }
}

object RideStore {
    private fun folder(context: Context) = File(context.filesDir, "rides").apply { mkdirs() }

    fun save(context: Context, record: RideRecord) {
        val route = JSONArray()
        // Points are positional [lat, lon, speed, lean, seconds]; older rides stop after speed or after lon.
        record.route.forEach { point ->
            val entry = JSONArray().put(point.latitude).put(point.longitude)
            point.speedKmh?.let { speed ->
                entry.put(speed.toDouble())
                if (point.leanDegrees != null && point.secondsFromStart != null) {
                    entry.put(point.leanDegrees.toDouble()).put(point.secondsFromStart.toDouble())
                }
            }
            route.put(entry)
        }
        val json = JSONObject()
            .put("startedAtMillis", record.startedAtMillis)
            .put("durationMillis", record.durationMillis)
            .put("movingMillis", record.movingMillis ?: JSONObject.NULL)
            .put("distanceMeters", record.distanceMeters)
            .put("topSpeedKmh", record.topSpeedKmh.toDouble())
            .put("maxLeanLeft", record.maxLeanLeft.toDouble())
            .put("maxLeanRight", record.maxLeanRight.toDouble())
            .put("maxGForce", record.maxGForce.toDouble())
            .put("maxAccelerationG", record.maxAccelerationG?.toDouble() ?: JSONObject.NULL)
            .put("maxBrakingG", record.maxBrakingG?.toDouble() ?: JSONObject.NULL)
            .put("maxCorneringG", record.maxCorneringG?.toDouble() ?: JSONObject.NULL)
            .put("phoneInHolder", record.phoneInHolder)
            .put("bestZeroTo60", record.bestZeroTo60?.toDouble() ?: JSONObject.NULL)
            .put("bestZeroTo100", record.bestZeroTo100?.toDouble() ?: JSONObject.NULL)
            .put("route", route)
        val samples = JSONArray()
        record.samples.forEach { sample ->
            samples.put(JSONArray().put(sample.secondsFromStart.toDouble()).put(sample.speedKmh.toDouble()).put(sample.leanDegrees.toDouble()))
        }
        json.put("samples", samples)
        File(folder(context), "${record.startedAtMillis}.json").writeText(json.toString())
        BatteryWidget.refresh(context)
    }

    fun delete(context: Context, startedAtMillis: Long) {
        File(folder(context), "$startedAtMillis.json").delete()
    }

    fun loadAll(context: Context): List<RideRecord> =
        folder(context).listFiles { file -> file.extension == "json" }.orEmpty()
            .mapNotNull { file -> runCatching { parse(JSONObject(file.readText())) }.getOrNull() }
            .sortedByDescending { record -> record.startedAtMillis }

    private fun parse(json: JSONObject): RideRecord {
        val routeArray = json.getJSONArray("route")
        val route = (0 until routeArray.length()).map { index ->
            val point = routeArray.getJSONArray(index)
            fun optionalAt(position: Int) = if (point.length() > position) point.getDouble(position).toFloat() else null
            RoutePoint(point.getDouble(0), point.getDouble(1), optionalAt(2), optionalAt(3), optionalAt(4))
        }
        fun optionalFloat(key: String) = if (!json.has(key) || json.isNull(key)) null else json.getDouble(key).toFloat()
        return RideRecord(
            startedAtMillis = json.getLong("startedAtMillis"),
            durationMillis = json.getLong("durationMillis"),
            distanceMeters = json.getDouble("distanceMeters"),
            topSpeedKmh = json.getDouble("topSpeedKmh").toFloat(),
            maxLeanLeft = json.getDouble("maxLeanLeft").toFloat(),
            maxLeanRight = json.getDouble("maxLeanRight").toFloat(),
            maxGForce = json.getDouble("maxGForce").toFloat(),
            bestZeroTo60 = optionalFloat("bestZeroTo60"),
            bestZeroTo100 = optionalFloat("bestZeroTo100"),
            route = route,
            movingMillis = if (json.has("movingMillis") && !json.isNull("movingMillis")) json.getLong("movingMillis") else null,
            samples = json.optJSONArray("samples")?.let { array ->
                (0 until array.length()).map { index ->
                    val sample = array.getJSONArray(index)
                    SpeedSample(sample.getDouble(0).toFloat(), sample.getDouble(1).toFloat(), sample.getDouble(2).toFloat())
                }
            }.orEmpty(),
            maxAccelerationG = optionalFloat("maxAccelerationG"),
            maxBrakingG = optionalFloat("maxBrakingG"),
            maxCorneringG = optionalFloat("maxCorneringG"),
            phoneInHolder = json.optBoolean("phoneInHolder"),
        )
    }
}

/** A ride ended less than this long ago is picked up again, so a quick stop does not split one ride in two. */
const val CONTINUE_RIDE_WITHIN_MILLIS = 5 * 60_000L

fun rideToContinue(rides: List<RideRecord>, nowMillis: Long): RideRecord? =
    rides.maxByOrNull { ride -> ride.startedAtMillis }
        ?.takeIf { ride -> nowMillis - (ride.startedAtMillis + ride.durationMillis) in 0..CONTINUE_RIDE_WITHIN_MILLIS }

fun RideRecord.resumedState() = RideState(
    isRiding = true,
    startedAtMillis = startedAtMillis,
    movingMillis = movingMillis ?: 0L,
    topSpeedKmh = topSpeedKmh,
    distanceMeters = distanceMeters,
    maxLeanLeft = maxLeanLeft,
    maxLeanRight = maxLeanRight,
    maxGForce = maxGForce,
    maxAccelerationG = maxAccelerationG ?: 0f,
    maxBrakingG = maxBrakingG ?: 0f,
    maxCorneringG = maxCorneringG ?: 0f,
    bestZeroTo60 = bestZeroTo60,
    bestZeroTo100 = bestZeroTo100,
)

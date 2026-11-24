package dev.x47dash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RoutePoint(val latitude: Double, val longitude: Double, val speedKmh: Float?)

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
)

object RideStore {
    private fun folder(context: Context) = File(context.filesDir, "rides").apply { mkdirs() }

    fun save(context: Context, record: RideRecord) {
        val route = JSONArray()
        record.route.forEach { point ->
            val entry = JSONArray().put(point.latitude).put(point.longitude)
            point.speedKmh?.let { speed -> entry.put(speed.toDouble()) }
            route.put(entry)
        }
        val json = JSONObject()
            .put("startedAtMillis", record.startedAtMillis)
            .put("durationMillis", record.durationMillis)
            .put("distanceMeters", record.distanceMeters)
            .put("topSpeedKmh", record.topSpeedKmh.toDouble())
            .put("maxLeanLeft", record.maxLeanLeft.toDouble())
            .put("maxLeanRight", record.maxLeanRight.toDouble())
            .put("maxGForce", record.maxGForce.toDouble())
            .put("bestZeroTo60", record.bestZeroTo60?.toDouble() ?: JSONObject.NULL)
            .put("bestZeroTo100", record.bestZeroTo100?.toDouble() ?: JSONObject.NULL)
            .put("route", route)
        File(folder(context), "${record.startedAtMillis}.json").writeText(json.toString())
    }

    fun loadAll(context: Context): List<RideRecord> =
        folder(context).listFiles { file -> file.extension == "json" }.orEmpty()
            .mapNotNull { file -> runCatching { parse(JSONObject(file.readText())) }.getOrNull() }
            .sortedByDescending { record -> record.startedAtMillis }

    private fun parse(json: JSONObject): RideRecord {
        val routeArray = json.getJSONArray("route")
        val route = (0 until routeArray.length()).map { index ->
            val point = routeArray.getJSONArray(index)
            RoutePoint(point.getDouble(0), point.getDouble(1), if (point.length() > 2) point.getDouble(2).toFloat() else null)
        }
        fun optionalFloat(key: String) = if (json.isNull(key)) null else json.getDouble(key).toFloat()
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
        )
    }
}

package dev.x47dash

import android.content.Context
import android.graphics.Bitmap
import android.media.session.MediaController
import kotlinx.coroutines.flow.MutableStateFlow

data class NextTurn(val distance: String, val instruction: String, val eta: String, val arrow: Bitmap?)

data class NowPlaying(val title: String, val artist: String, val isPlaying: Boolean)

data class LaunchResult(val label: String, val seconds: Float, val bestSeconds: Float, val atMillis: Long)

data class RideState(
    val isRiding: Boolean = false,
    val startedAtMillis: Long = 0L,
    val movingMillis: Long = 0L,
    val hasGpsFix: Boolean = false,
    val speedKmh: Float = 0f,
    val topSpeedKmh: Float = 0f,
    val distanceMeters: Double = 0.0,
    val headingDegrees: Float? = null,
    val altitudeMeters: Double? = null,
    val leanDegrees: Float = 0f,
    val maxLeanLeft: Float = 0f,
    val maxLeanRight: Float = 0f,
    val gForce: Float = 0f,
    val maxGForce: Float = 0f,
    val maxAccelerationG: Float = 0f,
    val maxBrakingG: Float = 0f,
    val maxCorneringG: Float = 0f,
    val lastZeroTo60: Float? = null,
    val lastZeroTo100: Float? = null,
    val bestZeroTo60: Float? = null,
    val bestZeroTo100: Float? = null,
    val lastLaunch: LaunchResult? = null,
)

object RideHub {
    val ride = MutableStateFlow(RideState())
    val nextTurn = MutableStateFlow<NextTurn?>(null)
    val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val callerName = MutableStateFlow<String?>(null)
    val finishedRide = MutableStateFlow<RideRecord?>(null)
    val bikeAlert = MutableStateFlow<BikeAlert?>(null)

    @Volatile
    var mediaController: MediaController? = null
}

object Prefs {
    private fun store(context: Context) = context.getSharedPreferences("x47dash", Context.MODE_PRIVATE)

    fun accentIndex(context: Context) = store(context).getInt("accent", 0)

    fun setAccentIndex(context: Context, index: Int) = store(context).edit().putInt("accent", index).apply()

    fun autoStart(context: Context) = store(context).getBoolean("auto_start", true)

    fun setAutoStart(context: Context, enabled: Boolean) = store(context).edit().putBoolean("auto_start", enabled).apply()

    fun batteryKwh(context: Context) = store(context).getFloat("battery_kwh", 11f).toDouble()

    fun setBatteryKwh(context: Context, kwh: Float) = store(context).edit().putFloat("battery_kwh", kwh).apply()

    fun tripResetAtMillis(context: Context) = store(context).getLong("trip_reset_at", 0L)

    fun resetTrip(context: Context) = store(context).edit().putLong("trip_reset_at", System.currentTimeMillis()).apply()

    fun speedAlertKmh(context: Context) = store(context).getInt("speed_alert_kmh", 0)

    fun setSpeedAlertKmh(context: Context, kmh: Int) = store(context).edit().putInt("speed_alert_kmh", kmh).apply()

    fun orientation(context: Context) =
        ScreenOrientation.entries.getOrElse(store(context).getInt("orientation", 0)) { ScreenOrientation.Auto }

    fun setOrientation(context: Context, orientation: ScreenOrientation) =
        store(context).edit().putInt("orientation", orientation.ordinal).apply()
}

enum class ScreenOrientation(val label: String) { Auto("Auto"), Portrait("Portrait"), Landscape("Landscape") }

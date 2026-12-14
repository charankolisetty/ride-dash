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
    val modelWhSoFar: Double = 0.0,
    val hasGpsFix: Boolean = false,
    val speedKmh: Float = 0f,
    /** What the speedometer shows: GPS speed, filled in between fixes from the motion sensors once that is learned. */
    val displaySpeedKmh: Float = 0f,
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
    val batteryAnchor = MutableStateFlow<BatteryAnchor?>(null)
    val tripStatus = MutableStateFlow<TripStatus?>(null)

    @Volatile
    var mediaController: MediaController? = null
}

object Prefs {
    private fun store(context: Context) = context.getSharedPreferences("x47dash", Context.MODE_PRIVATE)

    fun accentIndex(context: Context) = store(context).getInt("accent", 0)

    fun themeMode(context: Context) = ThemeMode.entries.getOrElse(store(context).getInt("theme_mode", 0)) { ThemeMode.Dark }

    fun setThemeMode(context: Context, mode: ThemeMode) = store(context).edit().putInt("theme_mode", mode.ordinal).apply()

    fun setAccentIndex(context: Context, index: Int) = store(context).edit().putInt("accent", index).apply()

    fun autoStart(context: Context) = store(context).getBoolean("auto_start", false)

    fun setAutoStart(context: Context, enabled: Boolean) = store(context).edit().putBoolean("auto_start", enabled).apply()

    private const val TRIP_EXPIRY_MILLIS = 3 * 24 * 3_600_000L

    fun tripPlan(context: Context): TripPlan? = runCatching {
        val json = org.json.JSONObject(store(context).getString("trip_plan", null) ?: return null)
        TripPlan(
            oneWayKm = json.getDouble("oneWayKm").toFloat(),
            returnTrip = json.getBoolean("returnTrip"),
            reservePercent = json.getInt("reservePercent"),
            startedAtMillis = json.getLong("startedAtMillis"),
        ).takeIf { plan -> System.currentTimeMillis() - plan.startedAtMillis < TRIP_EXPIRY_MILLIS }
    }.getOrNull()

    fun setTripPlan(context: Context, plan: TripPlan?) {
        val editor = store(context).edit()
        if (plan == null) {
            editor.remove("trip_plan")
        } else {
            editor.putString(
                "trip_plan",
                org.json.JSONObject()
                    .put("oneWayKm", plan.oneWayKm.toDouble())
                    .put("returnTrip", plan.returnTrip)
                    .put("reservePercent", plan.reservePercent)
                    .put("startedAtMillis", plan.startedAtMillis)
                    .toString()
            )
        }
        editor.apply()
    }

    fun bikeChoice(context: Context): BikeChoice? {
        val prefs = store(context)
        val modelId = prefs.getString("bike_model", null) ?: return null
        return BikeChoice(
            modelId = modelId,
            variantId = prefs.getString("bike_variant", null),
            customName = prefs.getString("bike_custom_name", null),
            customKwh = prefs.getFloat("bike_custom_kwh", 0f).takeIf { kwh -> kwh > 0f }?.toDouble(),
        )
    }

    fun setBikeChoice(context: Context, choice: BikeChoice) {
        store(context).edit()
            .putString("bike_model", choice.modelId)
            .putString("bike_variant", choice.variantId)
            .putString("bike_custom_name", choice.customName)
            .putFloat("bike_custom_kwh", choice.customKwh?.toFloat() ?: 0f)
            .apply()
    }

    fun onboarded(context: Context) = store(context).getBoolean("onboarded", false)

    fun setOnboarded(context: Context) = store(context).edit().putBoolean("onboarded", true).apply()

    fun useMiles(context: Context) = store(context).getBoolean("use_miles", false)

    fun setUseMiles(context: Context, miles: Boolean) = store(context).edit().putBoolean("use_miles", miles).apply()

    fun currency(context: Context) = store(context).getString("currency", "₹") ?: "₹"

    fun setCurrency(context: Context, symbol: String) = store(context).edit().putString("currency", symbol).apply()

    /** How much higher the bike's own speedometer reads than true speed, in percent. Only the live display uses it. */
    fun speedometerPercent(context: Context) = store(context).getInt("speedometer_percent", 0)

    fun setSpeedometerPercent(context: Context, percent: Int) = store(context).edit().putInt("speedometer_percent", percent).apply()

    fun phoneInHolder(context: Context) = store(context).getBoolean("phone_in_holder", false)

    fun setPhoneInHolder(context: Context, inHolder: Boolean) = store(context).edit().putBoolean("phone_in_holder", inHolder).apply()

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

package dev.x47dash

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.roundToInt

private const val KM_PER_MILE = 1.609344

/** Everything is stored in km and km/h; this only converts for display and for typed input. */
data class Units(val miles: Boolean, val currency: String) {
    val distanceUnit get() = if (miles) "mi" else "km"
    val speedUnit get() = if (miles) "mph" else "km/h"

    fun distanceValue(km: Double) = if (miles) km / KM_PER_MILE else km

    fun speedValue(kmh: Float) = if (miles) (kmh / KM_PER_MILE).toFloat() else kmh

    fun toKm(value: Double) = if (miles) value * KM_PER_MILE else value

    /** One decimal below 100, whole numbers above, as "%.1f" alone reads oddly for "1,234.5 km". */
    fun distanceNumber(km: Double): String {
        val value = distanceValue(km)
        return if (value < 100) "%.1f".format(value) else "${value.roundToInt()}"
    }

    fun distance(km: Double) = "${distanceNumber(km)} $distanceUnit"

    fun speed(kmh: Float) = "${speedValue(kmh).roundToInt()} $speedUnit"

    fun money(amount: Double) = "$currency${amount.roundToInt()}"

    companion object {
        fun of(context: Context) = Units(Prefs.useMiles(context), Prefs.currency(context))
    }
}

val LocalUnits = staticCompositionLocalOf { Units(miles = false, currency = "₹") }

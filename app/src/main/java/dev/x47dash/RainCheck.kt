package dev.x47dash

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class RainOutlook(val message: String, val likely: Boolean)

object RainCheck {
    private const val CACHE_MILLIS = 30 * 60_000L
    private const val LIKELY_PERCENT = 50
    private const val HOURS_AHEAD = 4

    @Volatile
    private var cached: Pair<Long, RainOutlook>? = null

    // Blocking network call; run it off the main thread.
    @SuppressLint("MissingPermission")
    fun fetch(context: Context): RainOutlook? {
        cached?.let { (fetchedAt, outlook) -> if (System.currentTimeMillis() - fetchedAt < CACHE_MILLIS) return outlook }
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val location = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { found -> found.time } ?: return null

        // Two decimal places is about 1 km, enough for a forecast without sending your exact position.
        val url = URL(
            String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&hourly=precipitation_probability&forecast_hours=%d&timezone=auto",
                location.latitude, location.longitude, HOURS_AHEAD,
            )
        )
        val body = (url.openConnection() as HttpURLConnection).run {
            connectTimeout = 8_000
            readTimeout = 8_000
            try {
                inputStream.bufferedReader().readText()
            } finally {
                disconnect()
            }
        }
        val hourly = JSONObject(body).getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val chances = hourly.getJSONArray("precipitation_probability")
        val wetHour = (0 until minOf(times.length(), chances.length())).firstOrNull { index ->
            !chances.isNull(index) && chances.getInt(index) >= LIKELY_PERCENT
        }
        val outlook = if (wetHour == null) {
            RainOutlook("No rain expected in the next $HOURS_AHEAD hours", likely = false)
        } else {
            val hour = LocalDateTime.parse(times.getString(wetHour)).format(DateTimeFormatter.ofPattern("h a", Locale.ENGLISH))
            RainOutlook("Rain likely around $hour, ${chances.getInt(wetHour)}% chance", likely = true)
        }
        cached = System.currentTimeMillis() to outlook
        return outlook
    }
}

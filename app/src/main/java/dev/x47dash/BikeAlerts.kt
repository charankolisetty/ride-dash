package dev.x47dash

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BikeAlert(val atMillis: Long, val title: String, val text: String)

object BikeAlertStore {
    const val ULTRAVIOLETTE_PACKAGE = "com.ultraviolette.uvapp"
    private const val KEPT_ALERTS = 100
    private const val REPEAT_WINDOW_MILLIS = 10 * 60_000L

    private fun file(context: Context) = File(context.filesDir, "bike_alerts.json")

    fun loadAll(context: Context): List<BikeAlert> = runCatching {
        val array = JSONArray(file(context).readText())
        (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            BikeAlert(entry.getLong("atMillis"), entry.getString("title"), entry.getString("text"))
        }
    }.getOrDefault(emptyList())

    // Returns false when the same alert was already logged recently, since apps re-post notifications on every update.
    fun add(context: Context, alert: BikeAlert): Boolean {
        val existing = loadAll(context)
        val latest = existing.firstOrNull()
        if (latest != null && latest.title == alert.title && latest.text == alert.text &&
            alert.atMillis - latest.atMillis < REPEAT_WINDOW_MILLIS
        ) return false
        val kept = (listOf(alert) + existing).take(KEPT_ALERTS)
        val array = JSONArray()
        kept.forEach { entry ->
            array.put(JSONObject().put("atMillis", entry.atMillis).put("title", entry.title).put("text", entry.text))
        }
        file(context).writeText(array.toString())
        return true
    }
}

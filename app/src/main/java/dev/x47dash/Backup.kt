package dev.x47dash

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A zip of every ride, battery log and reminder, plus the settings, so data survives a new phone or a reset. */
object Backup {
    private const val SETTINGS_ENTRY = "settings.json"
    private const val PREFS_NAME = "x47dash"
    private val SKIPPED = listOf("osmdroid", "profileInstalled", "profileinstaller")

    private fun dataFiles(context: Context) = context.filesDir.walkTopDown()
        .filter { file -> file.isFile }
        .filterNot { file -> SKIPPED.any { skipped -> file.relativeTo(context.filesDir).path.startsWith(skipped) } }

    fun export(context: Context, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            dataFiles(context).forEach { file ->
                zip.putNextEntry(ZipEntry(file.relativeTo(context.filesDir).invariantSeparatorsPath))
                file.inputStream().use { stream -> stream.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(SETTINGS_ENTRY))
            zip.write(settingsJson(context).toByteArray())
            zip.closeEntry()
        }
    }

    private fun settingsJson(context: Context): String {
        val json = JSONObject()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all.forEach { (key, value) ->
            val type = when (value) {
                is Boolean -> "boolean"
                is Int -> "int"
                is Long -> "long"
                is Float -> "float"
                else -> "string"
            }
            json.put(key, JSONObject().put("type", type).put("value", value))
        }
        return json.toString()
    }

    /** Replaces everything on this phone. Returns the number of rides restored, or throws if the file is not a backup. */
    fun restore(context: Context, input: InputStream): Int {
        val staging = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var settings: String? = null
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                if (entry.name == SETTINGS_ENTRY) {
                    settings = zip.readBytes().decodeToString()
                } else if (!entry.isDirectory) {
                    val target = File(staging, entry.name)
                    require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Unsafe path in backup" }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { stream -> zip.copyTo(stream) }
                }
            }
        }
        val savedSettings = settings ?: throw IllegalArgumentException("This file is not a backup from this app.")
        dataFiles(context).forEach { file -> file.delete() }
        File(context.filesDir, "rides").deleteRecursively()
        staging.copyRecursively(context.filesDir, overwrite = true)
        staging.deleteRecursively()
        restoreSettings(context, savedSettings)
        Bikes.apply(context)
        return File(context.filesDir, "rides").list()?.size ?: 0
    }

    private fun restoreSettings(context: Context, json: String) {
        val saved = JSONObject(json)
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear()
        saved.keys().forEach { key ->
            val entry = saved.getJSONObject(key)
            when (entry.getString("type")) {
                "boolean" -> editor.putBoolean(key, entry.getBoolean("value"))
                "int" -> editor.putInt(key, entry.getInt("value"))
                "long" -> editor.putLong(key, entry.getLong("value"))
                "float" -> editor.putFloat(key, entry.getDouble("value").toFloat())
                else -> editor.putString(key, entry.getString("value"))
            }
        }
        editor.apply()
    }
}

object GpxImport {
    private data class TrackPoint(val latitude: Double, val longitude: Double, val atMillis: Long?)

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val SPEED_SMOOTHING = 2

    /** Reads the first track of a GPX file into a ride. Lean and G force are not in GPX files, so they stay empty. */
    fun read(input: InputStream): RideRecord {
        val points = parse(input)
        require(points.size >= 2) { "No track points found in this GPX file." }
        val startMillis = points.first().atMillis ?: System.currentTimeMillis()
        val seconds = points.mapIndexed { index, point -> point.atMillis?.let { millis -> (millis - startMillis) / 1000f } ?: index.toFloat() }
        val gaps = (1 until points.size).map { index -> distanceMeters(points[index - 1], points[index]) }
        val rawSpeeds = listOf(0f) + gaps.mapIndexed { index, meters ->
            val elapsed = (seconds[index + 1] - seconds[index]).coerceAtLeast(0.5f)
            (meters / elapsed * 3.6).toFloat()
        }
        val speeds = rawSpeeds.indices.map { index ->
            rawSpeeds.subList((index - SPEED_SMOOTHING).coerceAtLeast(0), (index + SPEED_SMOOTHING + 1).coerceAtMost(rawSpeeds.size)).average().toFloat()
        }
        val durationMillis = (seconds.last() * 1000).toLong()
        val movingMillis = (1 until points.size).sumOf { index ->
            if (speeds[index] > 3f) ((seconds[index] - seconds[index - 1]) * 1000).toLong() else 0L
        }
        return RideRecord(
            startedAtMillis = startMillis,
            durationMillis = durationMillis,
            distanceMeters = gaps.sum(),
            topSpeedKmh = speeds.max(),
            maxLeanLeft = 0f,
            maxLeanRight = 0f,
            maxGForce = 0f,
            bestZeroTo60 = null,
            bestZeroTo100 = null,
            route = points.mapIndexed { index, point -> RoutePoint(point.latitude, point.longitude, speeds[index], null, seconds[index]) },
            movingMillis = movingMillis,
            samples = points.indices.map { index -> SpeedSample(seconds[index], speeds[index], 0f) },
        )
    }

    private fun parse(input: InputStream): List<TrackPoint> {
        val parser = Xml.newPullParser().apply { setInput(input, null) }
        val points = mutableListOf<TrackPoint>()
        var latitude: Double? = null
        var longitude: Double? = null
        var atMillis: Long? = null
        var readingTime = false
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "trkpt" -> {
                        latitude = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        longitude = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        atMillis = null
                    }
                    "time" -> readingTime = latitude != null
                }
                XmlPullParser.TEXT -> if (readingTime) atMillis = parseTime(parser.text.trim())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "time" -> readingTime = false
                    "trkpt" -> {
                        val pointLatitude = latitude
                        val pointLongitude = longitude
                        if (pointLatitude != null && pointLongitude != null) points += TrackPoint(pointLatitude, pointLongitude, atMillis)
                        latitude = null
                        longitude = null
                    }
                }
            }
        }
        return points
    }

    private fun parseTime(text: String): Long? =
        runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

    private fun distanceMeters(from: TrackPoint, to: TrackPoint): Double {
        val latitudeDelta = Math.toRadians(to.latitude - from.latitude)
        val longitudeDelta = Math.toRadians(to.longitude - from.longitude)
        val haversine = sin(latitudeDelta / 2) * sin(latitudeDelta / 2) +
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) * sin(longitudeDelta / 2) * sin(longitudeDelta / 2)
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(haversine), sqrt(1 - haversine))
    }
}

@Composable
fun BackupSection(activity: MainActivity) {
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }

    fun attempt(action: () -> String) {
        message = runCatching(action).getOrElse { error -> error.message ?: "That did not work. Try another file." }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) attempt {
            activity.contentResolver.openOutputStream(uri)?.use { stream -> Backup.export(activity, stream) }
            "Backup saved. Keep it somewhere safe, such as Google Drive."
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingRestore = uri }
    val gpxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) attempt {
            val ride = activity.contentResolver.openInputStream(uri)?.use(GpxImport::read) ?: error("Could not open the file.")
            RideStore.save(activity, ride)
            "Ride from ${formatTime("d MMM yyyy", ride.startedAtMillis)} imported. It has no lean or G force, as GPX files do not carry them."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NavRow(Icons.Filled.Save, "Save a backup", "Every ride, battery log, reminder and setting, in one file") {
            saveLauncher.launch("$APP_NAME backup ${formatTime("yyyy MM dd", System.currentTimeMillis())}.zip")
        }
        NavRow(Icons.Filled.Restore, "Restore a backup", "Replaces what is on this phone") {
            restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        NavRow(Icons.Filled.Route, "Import a GPX ride", "Add a ride recorded by another app") {
            gpxLauncher.launch(arrayOf("application/gpx+xml", "application/octet-stream", "text/xml", "*/*"))
        }
        message?.let { text -> Text(text, color = Palette.Paper, fontSize = 14.sp) }
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = Palette.Graphite,
            title = { Text("Restore this backup?", color = Palette.Paper) },
            text = { Text("All rides, battery logs, reminders and settings on this phone are replaced by the ones in the backup.", color = Palette.Fog) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    attempt {
                        val rides = activity.contentResolver.openInputStream(uri)?.use { stream -> Backup.restore(activity, stream) } ?: 0
                        "Restored $rides rides. Restart the app to see everything."
                    }
                }) { Text("Restore", color = Palette.Signal) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel", color = Palette.Paper) } },
        )
    }
}

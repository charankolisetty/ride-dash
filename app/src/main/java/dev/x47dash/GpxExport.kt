package dev.x47dash

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

object GpxExport {
    fun share(context: Context, ride: RideRecord) {
        val folder = File(context.cacheDir, "gpx").apply { mkdirs() }
        val name = "X47 ride ${formatTime("d MMM yyyy, h:mm a", ride.startedAtMillis)}"
        val file = File(folder, "x47-ride-${formatTime("yyyy-MM-dd-HHmm", ride.startedAtMillis)}.gpx")
        file.writeText(buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<gpx version="1.1" creator="$APP_NAME" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
            append("<trk><name>").append(name).append("</name><trkseg>\n")
            ride.route.forEach { (latitude, longitude) ->
                append(String.format(Locale.US, "<trkpt lat=\"%.6f\" lon=\"%.6f\"/>\n", latitude, longitude))
            }
            append("</trkseg></trk></gpx>\n")
        })
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/gpx+xml")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share ride"))
    }
}

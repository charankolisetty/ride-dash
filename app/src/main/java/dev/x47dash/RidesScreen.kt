package dev.x47dash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun RidesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val rides = remember { RideStore.loadAll(context) }
    var expandedRide by remember { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        ScreenHeader("Rides", onBack)
        if (rides.isEmpty()) {
            Text("Your rides show up here once you ride more than 300 m.", color = Palette.Fog, fontSize = 16.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(rides, key = { ride -> ride.startedAtMillis }) { ride ->
                RideItem(
                    ride = ride,
                    expanded = expandedRide == ride.startedAtMillis,
                    onToggle = {
                        expandedRide = if (expandedRide == ride.startedAtMillis) null else ride.startedAtMillis
                    },
                )
            }
        }
    }
}

@Composable
private fun RideItem(ride: RideRecord, expanded: Boolean, onToggle: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Graphite)
            .clickable(onClick = onToggle)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime("EEE d MMM, h:mm a", ride.startedAtMillis), color = Palette.Paper, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text("${ride.durationMillis / 60_000} min", color = Palette.Fog, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", "%.1f".format(ride.distanceMeters / 1000), "km", Modifier.weight(1f), valueSize = 22.sp)
            Stat("Top speed", ride.topSpeedKmh.roundToInt().toString(), "km/h", Modifier.weight(1.2f), valueSize = 22.sp)
            Stat("Max lean", "${maxOf(ride.maxLeanLeft, ride.maxLeanRight).roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 22.sp)
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth()) {
                Stat("Lean left", "${ride.maxLeanLeft.roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 20.sp)
                Stat("Lean right", "${ride.maxLeanRight.roundToInt()}°", modifier = Modifier.weight(1f), valueSize = 20.sp)
                Stat("Max G", "%.2f".format(ride.maxGForce), modifier = Modifier.weight(1f), valueSize = 20.sp)
            }
            Row(Modifier.fillMaxWidth()) {
                Stat("0 to 60", secondsText(ride.bestZeroTo60), ride.bestZeroTo60?.let { "s" }, Modifier.weight(1f), valueSize = 20.sp)
                Stat("0 to 100", secondsText(ride.bestZeroTo100), ride.bestZeroTo100?.let { "s" }, Modifier.weight(2f), valueSize = 20.sp)
            }
            RouteTrace(ride.route, Modifier.fillMaxWidth().height(260.dp), interactive = true)
            val context = LocalContext.current
            Text(
                "Share GPX",
                color = Palette.Void,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Palette.Paper)
                    .clickable { GpxExport.share(context, ride) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

package dev.x47dash

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private data class SetupCheck(
    val title: String,
    val detail: String,
    val isDone: Boolean?,
    val action: () -> Unit,
)

@Composable
fun SettingsScreen(
    activity: MainActivity,
    accentIndex: Int,
    onAccentChange: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val accent = LocalAccent.current
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    var autoStart by remember { mutableStateOf(Prefs.autoStart(activity)) }
    var phoneInHolder by remember { mutableStateOf(Prefs.phoneInHolder(activity)) }
    var orientation by remember { mutableStateOf(Prefs.orientation(activity)) }
    var speedAlertKmh by remember { mutableIntStateOf(Prefs.speedAlertKmh(activity)) }
    val checks = remember(refreshKey) { setupChecks(activity) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader("Settings", onBack)

        SectionTitle("Colour")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ACCENTS.forEachIndexed { index, option ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(option.start, option.end)))
                            .border(3.dp, if (index == accentIndex) Palette.Paper else Color.Transparent, CircleShape)
                            .clickable(onClickLabel = option.name) { onAccentChange(index) }
                    )
                    Text(option.name, color = if (index == accentIndex) Palette.Paper else Palette.Fog, fontSize = 12.sp)
                }
            }
        }

        SectionTitle("Screen")
        OptionPills(ScreenOrientation.entries, orientation, { option -> option.label }) { option ->
            orientation = option
            Prefs.setOrientation(activity, option)
            activity.applyOrientation()
        }
        Text("Landscape keeps the dashboard sideways even when auto rotate is off.", color = Palette.Fog, fontSize = 14.sp)

        SectionTitle("Speed alert")
        OptionPills(SPEED_ALERT_OPTIONS, speedAlertKmh, { kmh -> if (kmh == 0) "Off" else "$kmh" }) { kmh ->
            speedAlertKmh = kmh
            Prefs.setSpeedAlertKmh(activity, kmh)
        }
        Text("Above this speed, in km/h, the ring turns red and a chime plays once.", color = Palette.Fog, fontSize = 14.sp)

        SectionTitle("Ride start")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Graphite).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Open on bike charger", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Plugging in opens the dashboard and starts a ride. Unplugging for a minute ends it.",
                    color = Palette.Fog,
                    fontSize = 13.sp,
                )
            }
            Switch(
                checked = autoStart,
                onCheckedChange = { enabled ->
                    autoStart = enabled
                    Prefs.setAutoStart(activity, enabled)
                    RideService.send(activity, if (enabled) RideService.ACTION_STANDBY else RideService.ACTION_SHUTDOWN)
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = accent.start,
                    checkedThumbColor = Palette.Paper,
                    uncheckedTrackColor = Palette.GraphiteLine,
                    uncheckedThumbColor = Palette.Fog,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }

        SectionTitle("Phone")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Graphite).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Phone in a holder", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Lean and cornering G are only measured properly when the phone is fixed to the bike. Rides without a holder are left out of those bests.",
                    color = Palette.Fog,
                    fontSize = 13.sp,
                )
            }
            Switch(
                checked = phoneInHolder,
                onCheckedChange = { inHolder ->
                    phoneInHolder = inHolder
                    Prefs.setPhoneInHolder(activity, inHolder)
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = accent.start,
                    checkedThumbColor = Palette.Paper,
                    uncheckedTrackColor = Palette.GraphiteLine,
                    uncheckedThumbColor = Palette.Fog,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }

        SectionTitle("Setup")
        checks.forEach { check -> SetupRow(check) }
    }
}

private val SPEED_ALERT_OPTIONS = listOf(0, 60, 80, 100, 120)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <Option> OptionPills(
    options: List<Option>,
    selected: Option,
    label: (Option) -> String,
    onSelect: (Option) -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(22.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { option ->
            val isSelected = option == selected
            Text(
                label(option),
                color = if (isSelected) Palette.Void else Palette.Paper,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(shape)
                    .then(if (isSelected) Modifier.background(accent.brush()) else Modifier.background(Palette.Raised).border(1.dp, Palette.Edge, shape))
                    .clickable { onSelect(option) }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
fun SectionTitle(title: String) {
    Text(title, color = Palette.Paper, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun SetupRow(check: SetupCheck) {
    val accent = LocalAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Palette.Graphite)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(check.title, color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(check.detail, color = Palette.Fog, fontSize = 13.sp)
        }
        if (check.isDone == true) {
            Text("On", color = accent.end, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        } else {
            Text(
                "Open",
                color = Palette.Void,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Palette.Paper)
                    .clickable(onClick = check.action)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }
}

private fun setupChecks(activity: MainActivity): List<SetupCheck> = listOf(
    SetupCheck(
        title = "Location",
        detail = "Speed, distance, lean angle and your route.",
        isDone = activity.hasLocationPermission(),
        action = { activity.requestLocation() },
    ),
    SetupCheck(
        title = "Maps link",
        detail = "Notification access for the next turn from Google Maps, music controls and caller names.",
        isDone = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName),
        action = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
    ),
    SetupCheck(
        title = "Battery",
        detail = "No battery restrictions, so Android does not stop the dashboard during a ride.",
        isDone = activity.isBatteryUnrestricted(),
        action = { activity.requestBatteryUnrestricted() },
    ),
    SetupCheck(
        title = "Xiaomi autostart",
        detail = "Turn on Autostart for X47 Dash so it is ready for the charger after the phone restarts.",
        isDone = null,
        action = { activity.openMiuiAutostart() },
    ),
    SetupCheck(
        title = "Split screen",
        detail = "Puts the dashboard and Google Maps side by side when a ride starts. Turn on X47 Dash split screen in Accessibility.",
        isDone = SplitScreenService.isEnabled,
        action = { activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
    ),
    SetupCheck(
        title = "Maps floating window",
        detail = "Allow Picture in picture for Google Maps. While navigating, Maps then floats over the dashboard.",
        isDone = null,
        action = {
            activity.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${NavListener.MAPS_PACKAGE}"))
            )
        },
    ),
    SetupCheck(
        title = "Display over other apps",
        detail = "Lets the dashboard open itself when you plug in.",
        isDone = Settings.canDrawOverlays(activity),
        action = {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${activity.packageName}"))
            )
        },
    ),
    SetupCheck(
        title = "Xiaomi background pop ups",
        detail = "Allow \"Display pop-up windows while running in the background\".",
        isDone = null,
        action = { activity.openMiuiPermissions() },
    ),
)

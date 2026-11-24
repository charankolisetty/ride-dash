package dev.x47dash

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
    accent: Color,
    accentIndex: Int,
    onAccentChange: (Int) -> Unit,
    onBack: () -> Unit,
) {
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    var autoStart by remember { mutableStateOf(Prefs.autoStart(activity)) }
    var orientation by remember { mutableStateOf(Prefs.orientation(activity)) }
    val checks = remember(refreshKey) { setupChecks(activity) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("Settings", onBack)

        SectionTitle("Accent colour")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ACCENTS.forEachIndexed { index, option ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(option.color)
                            .border(3.dp, if (index == accentIndex) Color.White else Color.Transparent, CircleShape)
                            .clickable { onAccentChange(index) }
                    )
                    Text(option.name, color = MutedColor, fontSize = 11.sp)
                }
            }
        }

        SectionTitle("Screen")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenOrientation.entries.forEach { option ->
                val selected = option == orientation
                Text(
                    option.label,
                    color = if (selected) Color.Black else Color.White,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) accent else PanelColor)
                        .clickable {
                            orientation = option
                            Prefs.setOrientation(activity, option)
                            activity.applyOrientation()
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
        Text(
            "Landscape turns the dashboard sideways even when auto rotate is off.",
            color = MutedColor,
            fontSize = 14.sp,
        )

        SectionTitle("Ride start")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Open on bike charger", color = Color.White, fontSize = 17.sp)
                Text(
                    "Plugging in opens the dashboard and starts a ride. Unplugging for a minute ends it.",
                    color = MutedColor,
                    fontSize = 14.sp,
                )
            }
            Switch(
                checked = autoStart,
                onCheckedChange = { enabled ->
                    autoStart = enabled
                    Prefs.setAutoStart(activity, enabled)
                    RideService.send(activity, if (enabled) RideService.ACTION_STANDBY else RideService.ACTION_SHUTDOWN)
                },
            )
        }

        SectionTitle("Setup")
        checks.forEach { check -> SetupRow(check, accent) }
        Text(
            "On Xiaomi phones, also turn on Autostart and set Battery saver to No restrictions for X47 Dash. " +
                "Otherwise the phone may stop it in the background.",
            color = MutedColor,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun SetupRow(check: SetupCheck, accent: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PanelColor)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(check.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(check.detail, color = MutedColor, fontSize = 13.sp)
        }
        if (check.isDone == true) {
            Text("Done", color = accent, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp))
        } else {
            OutlinedButton(onClick = check.action) { Text("Open", color = accent) }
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
        title = "Notification access",
        detail = "Next turn from Google Maps, music controls and caller names.",
        isDone = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName),
        action = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
    ),
    SetupCheck(
        title = "Split screen helper",
        detail = "Puts the dashboard and Google Maps side by side. Turn on X47 Dash split screen in Accessibility.",
        isDone = SplitScreenService.isEnabled,
        action = { activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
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

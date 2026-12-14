package dev.x47dash

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_AUTO_RIDE = "auto_ride"
        private const val SPLIT_SETTLE_MILLIS = 300L
        private const val SPLIT_FALLBACK_MILLIS = 1_500L
    }

    private var pendingRideByCharger: Boolean? = null
    private var mapsWaitingForSplit = false

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val byCharger = pendingRideByCharger
        pendingRideByCharger = null
        if (granted && byCharger != null) startRide(byCharger)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        Bikes.apply(this)
        applyOrientation()
        if (intent.getStringExtra("orientation") == "landscape") requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (DevLaunch.open(intent) == "riding" && !RideHub.ride.value.isRiding) RideHub.ride.value = DevLaunch.sampleRide(System.currentTimeMillis())
        reconnectMapsLink()
        if (Prefs.autoStart(this)) RideService.send(this, RideService.ACTION_STANDBY)
        setContent { DashApp(this) }
        if (!handleAutoRide(intent) && !hasLocationPermission()) requestLocation()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAutoRide(intent)
    }

    private fun handleAutoRide(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_AUTO_RIDE, false) != true) return false
        intent.removeExtra(EXTRA_AUTO_RIDE)
        startRide(byCharger = true)
        return true
    }

    fun applyOrientation() {
        requestedOrientation = when (Prefs.orientation(this)) {
            ScreenOrientation.Auto -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            ScreenOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun requestLocation() = locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)

    fun startRide(byCharger: Boolean) {
        if (!hasLocationPermission()) {
            pendingRideByCharger = byCharger
            requestLocation()
            return
        }
        startForegroundService(
            Intent(this, RideService::class.java)
                .setAction(RideService.ACTION_START_RIDE)
                .putExtra(RideService.EXTRA_BY_CHARGER, byCharger)
        )
        reconnectMapsLink()
    }

    // Opens Maps in the other half of a split screen. MIUI needs the split to settle before Maps is launched into it.
    // Each tap checks the window afresh: closing Maps ends the split, so the next tap has to start a new one.
    fun openMaps() {
        when {
            isInMultiWindowMode -> launchMapsAdjacent()
            SplitScreenService.enterSplitScreen() -> {
                mapsWaitingForSplit = true
                window.decorView.postDelayed({ launchMapsIfWaiting() }, SPLIT_FALLBACK_MILLIS)
            }
            else -> launchMapsFullScreen()
        }
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (isInMultiWindowMode) window.decorView.postDelayed({ launchMapsIfWaiting() }, SPLIT_SETTLE_MILLIS)
    }

    private fun launchMapsIfWaiting() {
        if (!mapsWaitingForSplit) return
        mapsWaitingForSplit = false
        launchMapsAdjacent()
    }

    private fun launchMapsAdjacent() {
        val maps = packageManager.getLaunchIntentForPackage(NavListener.MAPS_PACKAGE) ?: return
        startActivity(maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
    }

    // MIUI does not rebind a notification listener after the app is killed, so ask for it each time.
    private fun reconnectMapsLink() {
        if (NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)) {
            NotificationListenerService.requestRebind(ComponentName(this, NavListener::class.java))
        }
    }

    fun stopRide() = RideService.send(this, RideService.ACTION_STOP_RIDE)

    // Without the split screen helper, Google Maps shrinks into its own floating window when the dashboard comes back to the front.
    private fun launchMapsFullScreen() {
        val maps = packageManager.getLaunchIntentForPackage(NavListener.MAPS_PACKAGE) ?: return
        startActivity(maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun isBatteryUnrestricted() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    @SuppressLint("BatteryLife")
    fun requestBatteryUnrestricted() {
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }

    fun openMiuiAutostart() {
        val autostart = Intent().setComponent(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        )
        runCatching { startActivity(autostart) }.onFailure { openMiuiPermissions() }
    }

    fun openMiuiPermissions() {
        val miuiEditor = Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName)
        runCatching { startActivity(miuiEditor) }.onFailure {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }
}

package dev.x47dash

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_AUTO_RIDE = "auto_ride"
        private const val SPLIT_SCREEN_SETTLE_MILLIS = 800L
    }

    private var pendingRideByCharger: Boolean? = null

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val byCharger = pendingRideByCharger
        pendingRideByCharger = null
        if (granted && byCharger != null) startRide(byCharger)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        applyOrientation()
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
        if (isInMultiWindowMode || SplitScreenService.isEnabled) openMaps()
    }

    fun stopRide() = RideService.send(this, RideService.ACTION_STOP_RIDE)

    fun openMaps() {
        val maps = packageManager.getLaunchIntentForPackage(NavListener.MAPS_PACKAGE) ?: return
        maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        when {
            isInMultiWindowMode -> startActivity(maps)
            SplitScreenService.enterSplitScreen() ->
                window.decorView.postDelayed({ startActivity(maps) }, SPLIT_SCREEN_SETTLE_MILLIS)
            else -> startActivity(maps)
        }
    }

    fun openMiuiPermissions() {
        val miuiEditor = Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName)
        runCatching { startActivity(miuiEditor) }.onFailure {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }
}

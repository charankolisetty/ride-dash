package dev.x47dash

import android.content.Intent

/**
 * Launch extras for checking screens from a laptop, since MIUI blocks injected taps:
 * adb shell am start -n dev.x47dash/.MainActivity --es open settings|charging|reminders|onboarding|readings|charges|alerts|months|ride|summary|riding|log|trip
 * --es tab Rides --es orientation landscape --es theme Light --ei height 400 (dp, to see the ride screen as it looks in split screen). "riding" shows the ride screen with sample numbers; nothing is recorded.
 */
object DevLaunch {
    fun open(intent: Intent?): String? = intent?.getStringExtra("open")

    fun sampleRide(nowMillis: Long) = RideState(
        isRiding = true,
        startedAtMillis = nowMillis - 25 * 60_000L,
        movingMillis = 21 * 60_000L,
        modelWhSoFar = 900.0,
        hasGpsFix = true,
        speedKmh = 72f,
        displaySpeedKmh = 72f,
        topSpeedKmh = 98f,
        distanceMeters = 18_400.0,
        headingDegrees = 135f,
        leanDegrees = -18f,
        maxLeanLeft = 22f,
        maxLeanRight = 25f,
        gForce = 0.3f,
    )
}

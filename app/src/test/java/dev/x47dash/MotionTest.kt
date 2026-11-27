package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    private val second = 1_000_000_000L

    @Test
    fun driftWhileStillShowsZero() {
        val gate = SpeedGate()
        val drift = listOf(1.2f, 4.1f, 6.3f, 2.0f, 5.5f, 3.3f)
        drift.forEach { raw -> assertEquals(0f, gate.filter(raw, accuracyKmh = null, stationary = true)) }
    }

    @Test
    fun driftBelowAccuracyStaysZeroWithoutSensors() {
        val gate = SpeedGate()
        assertEquals(0f, gate.filter(6f, accuracyKmh = 9f, stationary = false))
        assertEquals(20f, gate.filter(20f, accuracyKmh = 3f, stationary = false))
    }

    @Test
    fun fullPullFromStopLogsBothTargets() {
        val detector = LaunchDetector()
        val results = mutableMapOf<Int, Float>()
        // Two seconds stopped (gated to 0), then about 12 km/h gained per second.
        listOf(0f, 0f, 12f, 24f, 36f, 48f, 60.5f, 72f, 84f, 96f, 108f).forEachIndexed { index, speed ->
            detector.onFix(index * second, speed).forEach { (target, seconds) -> results[target] = seconds }
        }
        assertEquals(5.0f, results.getValue(60), 0.2f)
        assertEquals(8.3f, results.getValue(100), 0.2f)
    }

    @Test
    fun sensorStartTimeIsUsedWhenAvailable() {
        val detector = LaunchDetector()
        detector.onFix(0, 0f)
        detector.onMovementStart(800_000_000L)
        var zeroToSixty: Float? = null
        listOf(15f, 30f, 45f, 61f).forEachIndexed { index, speed ->
            detector.onFix((index + 1) * second, speed).forEach { (target, seconds) -> if (target == 60) zeroToSixty = seconds }
        }
        assertEquals(3.1f, zeroToSixty!!, 0.2f)
    }

    @Test
    fun steadyPullAndBrakeGiveMatchingG() {
        val meter = LongitudinalG()
        var latest: Float? = null
        // 12 km/h gained each second is 3.33 m/s², about 0.34 G.
        listOf(0f, 12f, 24f, 36f, 48f).forEachIndexed { index, speed -> latest = meter.onFix(index * second, speed) ?: latest }
        assertEquals(0.34f, latest!!, 0.01f)
        listOf(36f, 24f, 12f).forEachIndexed { index, speed -> latest = meter.onFix((5 + index) * second, speed) ?: latest }
        assertEquals(-0.34f, latest!!, 0.01f)
    }

    @Test
    fun steadyCruiseReadsNearZeroG() {
        val meter = LongitudinalG()
        var latest: Float? = null
        listOf(60f, 61f, 59f, 60f, 61f, 60f).forEachIndexed { index, speed -> latest = meter.onFix(index * second, speed) ?: latest }
        assertTrue("cruise read ${latest!!}", kotlin.math.abs(latest!!) < 0.05f)
    }

    @Test
    fun pullWithABrakeOnTheWayIsIgnored() {
        val detector = LaunchDetector()
        val results = mutableListOf<Pair<Int, Float>>()
        listOf(0f, 15f, 30f, 40f, 25f, 40f, 55f, 65f).forEachIndexed { index, speed ->
            results += detector.onFix(index * second, speed)
        }
        assertTrue(results.isEmpty())
    }
}

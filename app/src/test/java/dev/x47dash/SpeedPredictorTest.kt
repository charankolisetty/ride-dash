package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedPredictorTest {
    private val samplesPerSecond = 50
    private val stepNanos = 1_000_000_000L / samplesPerSecond

    /** The phone is mounted so the bike's forward direction is its own y axis. */
    private fun pushAlongY(predictor: SpeedPredictor, startNanos: Long, seconds: Float, metersPerSecondSquared: Float): Long {
        var nanos = startNanos
        repeat((seconds * samplesPerSecond).toInt()) {
            nanos += stepNanos
            predictor.onAcceleration(nanos, floatArrayOf(0.1f, metersPerSecondSquared, 0f))
        }
        return nanos
    }

    private fun learn(predictor: SpeedPredictor): Pair<Long, Float> {
        var nanos = 1_000_000_000L
        var kmh = 20f
        predictor.onGpsFix(nanos, kmh)
        repeat(4) {
            nanos = pushAlongY(predictor, nanos, 1f, 2f)
            kmh += 7.2f
            predictor.onGpsFix(nanos, kmh)
            nanos = pushAlongY(predictor, nanos, 1f, -2f)
            kmh -= 7.2f
            predictor.onGpsFix(nanos, kmh)
        }
        return nanos to kmh
    }

    @Test
    fun showsGpsSpeedUntilForwardIsLearned() {
        val predictor = SpeedPredictor()
        predictor.onGpsFix(1_000_000_000L, 30f)
        pushAlongY(predictor, 1_000_000_000L, 0.5f, 3f)
        assertFalse(predictor.isLearned)
        assertEquals(30f, predictor.speedKmh, 0.001f)
    }

    @Test
    fun quickBurstShowsBeforeTheNextGpsFix() {
        val predictor = SpeedPredictor()
        val (nanos, kmh) = learn(predictor)
        assertTrue(predictor.isLearned)
        val start = predictor.speedKmh
        pushAlongY(predictor, nanos, 0.5f, 3f)
        // 3 m/s² for half a second adds 5.4 km/h before GPS knows about it.
        assertEquals(start + 5.4f, predictor.speedKmh, 0.6f)
        assertEquals(20f, kmh, 0.01f)
    }

    @Test
    fun hardBrakingShowsAtOnce() {
        val predictor = SpeedPredictor()
        val (nanos, _) = learn(predictor)
        val start = predictor.speedKmh
        pushAlongY(predictor, nanos, 0.5f, -6f)
        assertEquals(start - 10.8f, predictor.speedKmh, 0.8f)
    }

    @Test
    fun stoppedMeansZero() {
        val predictor = SpeedPredictor()
        val (nanos, _) = learn(predictor)
        predictor.onGpsFix(nanos + 1_000_000_000L, 0f)
        pushAlongY(predictor, nanos + 1_000_000_000L, 0.5f, 2f)
        assertEquals(0f, predictor.speedKmh, 0.001f)
    }
}

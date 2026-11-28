package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideStatsTest {
    private fun ride(lean: Float, corneringG: Float, brakingG: Float, inHolder: Boolean) = RideRecord(
        startedAtMillis = 0,
        durationMillis = 60_000,
        distanceMeters = 1_000.0,
        topSpeedKmh = 60f,
        maxLeanLeft = lean,
        maxLeanRight = 0f,
        maxGForce = corneringG,
        bestZeroTo60 = null,
        bestZeroTo100 = null,
        route = emptyList(),
        maxAccelerationG = 0.3f,
        maxBrakingG = brakingG,
        maxCorneringG = corneringG,
        phoneInHolder = inHolder,
    )

    @Test
    fun ridesWithoutHolderStayOutOfLeanAndCorneringBests() {
        val bests = RideStats.bests(listOf(ride(lean = 40f, corneringG = 0.9f, brakingG = 0.5f, inHolder = false)))
        assertNull(bests.maxLean)
        assertNull(bests.maxCorneringG)
        assertEquals(0.5f, bests.maxBrakingG!!.value, 0.001f)
    }

    @Test
    fun ridesInHolderCount() {
        val bests = RideStats.bests(
            listOf(
                ride(lean = 40f, corneringG = 0.9f, brakingG = 0.5f, inHolder = false),
                ride(lean = 28f, corneringG = 0.6f, brakingG = 0.4f, inHolder = true),
            )
        )
        assertEquals(28f, bests.maxLean!!.value, 0.001f)
        assertEquals(0.6f, bests.maxCorneringG!!.value, 0.001f)
    }
}

package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DataFixesTest {
    private val hour = 3_600_000L

    private fun ride(startedAtMillis: Long, durationMillis: Long) = RideRecord(
        startedAtMillis = startedAtMillis,
        durationMillis = durationMillis,
        distanceMeters = 2300.0,
        topSpeedKmh = 61f,
        maxLeanLeft = 12f,
        maxLeanRight = 9f,
        maxGForce = 0.4f,
        bestZeroTo60 = 6.9f,
        bestZeroTo100 = null,
        route = emptyList(),
        movingMillis = 240_000L,
    )

    @Test
    fun parkedDrainCountsOnlyTimeNotRiding() {
        assertEquals(1.5, BatteryTracker.parkedDrainPercent(0L, 24 * hour, emptyList()), 1e-9)
        val rides = listOf(ride(2 * hour, 12 * hour))
        assertEquals(0.75, BatteryTracker.parkedDrainPercent(0L, 24 * hour, rides), 1e-9)
    }

    @Test
    fun rideEndedMinutesAgoIsContinued() {
        val last = ride(1_000_000L, 600_000L)
        val ended = last.startedAtMillis + last.durationMillis
        assertEquals(last, rideToContinue(listOf(ride(0L, 1000L), last), ended + 60_000L))
        assertNull(rideToContinue(listOf(last), ended + 6 * 60_000L))
    }

    @Test
    fun continuedRideKeepsItsStats() {
        val state = ride(1_000_000L, 600_000L).resumedState()
        assertEquals(1_000_000L, state.startedAtMillis)
        assertEquals(2300.0, state.distanceMeters, 1e-9)
        assertEquals(61f, state.topSpeedKmh, 1e-6f)
        assertEquals(6.9f, state.bestZeroTo60!!, 1e-6f)
        assertEquals(240_000L, state.movingMillis)
    }
}

package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportAndUnitsTest {
    @Test
    fun milesConvertForDisplayAndInput() {
        val miles = Units(miles = true, currency = "£")
        assertEquals("62 mph", miles.speed(100f))
        assertEquals("6.2 mi", miles.distance(10.0))
        assertEquals(16.09, miles.toKm(10.0), 0.01)
        assertEquals("£12", miles.money(12.4))
    }

    @Test
    fun kilometresStayAsTheyAre() {
        val kilometres = Units(miles = false, currency = "₹")
        assertEquals("150 km", kilometres.distance(150.2))
        assertEquals("12.5 km", kilometres.distance(12.5))
    }

    @Test
    fun carbonSavedComparesPetrolWithGrid() {
        // 400 km on petrol at 40 km per litre is 10 litres, 23.1 kg; 24 kWh from the grid is 17.04 kg.
        assertEquals(6.06, MonthlyReport.co2SavedKg(400.0, 24.0), 0.01)
    }

    @Test
    fun reportGroupsRidesAndChargesByMonth() {
        val november = 1_795_000_000_000L
        val ride = RideRecord(november, 3_600_000, 50_000.0, 80f, 0f, 0f, 0f, null, null, emptyList())
        val charge = BatteryReading(november + 1_000, 100, justCharged = true, missedRide = false, chargedFromPercent = 50, pricePerUnit = 8f)
        val report = MonthlyReport.build(listOf(ride), listOf(charge), { 3_000.0 }, 10_000.0).single()
        assertEquals(50.0, report.distanceKm, 0.001)
        assertEquals(3.0, report.energyKwh, 0.001)
        assertEquals(40.0, report.chargingSpend, 0.001)
        assertEquals(1, report.rides)
    }
}

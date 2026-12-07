package dev.x47dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BikesTest {
    private val catalog = Bikes.parse(File("src/main/assets/bikes.json").readText())

    @Test
    fun everyVariantNamesOnlyKnownChargers() {
        catalog.models.forEach { model ->
            assertTrue("${model.name} has no variants", model.variants.isNotEmpty())
            model.variants.forEach { variant ->
                assertTrue("${model.name} ${variant.name} has no chargers", variant.chargerIds.isNotEmpty())
                variant.chargerIds.forEach { chargerId ->
                    assertTrue("${model.name} ${variant.name} names unknown charger $chargerId", chargerId in catalog.chargers)
                }
                assertTrue("${model.name} ${variant.name} battery looks wrong", variant.batteryKwh in 1.0..30.0)
            }
        }
    }

    @Test
    fun reconPlusKeepsPublishedBoostTimeAndFreeSupernova() {
        val bike = Bikes.build(catalog, BikeChoice("x47", "recon-plus"))
        assertNotNull(bike)
        assertEquals(10.3, bike!!.batteryKwh, 0.001)
        assertEquals("Boost", bike.chargers.first().name)
        assertEquals(120, bike.chargers.first().minutesFor20To80)
        assertFalse(bike.chargers.first { charger -> charger.id == "supernova12" }.paidPerUnit)
        assertEquals(285.0, bike.massKg, 0.001)
    }

    @Test
    fun smallerPackChargesFaster() {
        val original = Bikes.build(catalog, BikeChoice("x47", "original"))!!
        assertEquals(207, original.chargers.first { charger -> charger.id == "portable" }.minutesFor20To80)
    }

    @Test
    fun customBikeUsesTypedBattery() {
        val bike = Bikes.build(catalog, BikeChoice(Bikes.CUSTOM_ID, null, "Test bike", 5.0))!!
        assertEquals("Test bike", bike.name)
        assertEquals(5.0, bike.batteryKwh, 0.001)
    }
}

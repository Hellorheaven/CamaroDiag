package com.camarodiag.gen5.control

import com.camarodiag.gen5.domain.model.VehicleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleControlCatalogAvailabilityTest {
    @Test fun allPresentControlsAreExplicitlyUnimplemented() {
        val controls = VehicleControlCatalog().forVehicle(VehicleProfile())
        assertEquals(VehicleControlId.entries.size, controls.size)
        assertEquals(VehicleControlId.entries.toSet(), controls.map { it.id }.toSet())
        assertTrue(controls.all { it.availability == ControlAvailability.NOT_IMPLEMENTED })
        assertFalse(controls.any { it.availability == ControlAvailability.AVAILABLE })
    }
    @Test fun qualifiedClimateActionsRequireMatchingCamaroYear() {
        val catalog = VehicleControlCatalog()
        val action = VehicleControlId.HVAC_FAN_INCREASE
        val valid = VehicleProfile(modelYear = 2012, vin = "2G1FA1E30C9104199")
        val enabled = catalog.forVehicle(valid, setOf(action))
        assertEquals(ControlAvailability.AVAILABLE, enabled.first { it.id == action }.availability)
        assertTrue(enabled.filter { it.id != action }.none { it.availability == ControlAvailability.AVAILABLE })
        for (invalid in listOf(valid.copy(vin = ""), valid.copy(modelYear = 2013),
            valid.copy(vin = "WF0TK3SS7PMA00001"))) {
            assertFalse(catalog.forVehicle(invalid, setOf(action)).any {
                it.availability == ControlAvailability.AVAILABLE
            })
        }
    }

}

package com.camarodiag.gen5.control

import org.junit.Assert.*
import org.junit.Test

/** Camaro 2012 manual-HVAC safety and catalogue regression (release suite only). */
class HvacInterlocksTest {
    @Test fun every2012ClimateButtonHasDistinctControlAndTargetRoute() {
        val actions = VehicleControlCatalog().forVehicle(com.camarodiag.gen5.domain.model.VehicleProfile())
        val climate = actions.filter { it.group == VehicleControlGroup.CLIMATE }
        assertEquals(18, climate.size)
        assertEquals(18, climate.map { it.id }.distinct().size)
        assertEquals(16, climate.count { it.target == VehicleControlTarget.HVAC })
        // Rear defog path is not a guessed direct BCM/PID route.
        assertEquals(2, climate.count { it.target == VehicleControlTarget.REAR_DEFOG_CIRCUIT })
        assertEquals(2, climate.count { it.target == VehicleControlTarget.SEAT_HEATING })
        assertTrue(climate.none { it.availability == ControlAvailability.AVAILABLE })
        assertTrue(climate.none { it.explanationFr.isBlank() || it.explanationEn.isBlank() })
    }

    @Test fun recirculationRequiresObservedNonDemistingModeAndRealEquipment() {
        val control = VehicleControlId.HVAC_RECIRCULATE
        val equipped = setOf(control)
        assertFalse(HvacInterlocks.admitted(control, null, equipped))
        assertFalse(HvacInterlocks.admitted(control, HvacInterlocks.AirMode.DEFROST_WINDSHIELD, equipped))
        assertFalse(HvacInterlocks.admitted(control, HvacInterlocks.AirMode.DEFOG_WINDSHIELD_AND_FLOOR, equipped))
        assertFalse(HvacInterlocks.admitted(control, HvacInterlocks.AirMode.FACE, emptySet()))
        assertTrue(HvacInterlocks.admitted(control, HvacInterlocks.AirMode.FACE, equipped))
        assertTrue(HvacInterlocks.admitted(control, HvacInterlocks.AirMode.FLOOR, equipped))
    }

    @Test fun manualCamaroHasFiveDistinctAirDistributionModes() {
        val modes = setOf(
            VehicleControlId.HVAC_VENT_FACE,
            VehicleControlId.HVAC_VENT_FACE_FLOOR,
            VehicleControlId.HVAC_VENT_FLOOR,
            VehicleControlId.HVAC_DEFOG_WINDSHIELD_FLOOR,
            VehicleControlId.HVAC_DEFROST_WINDSHIELD
        ).mapNotNull(HvacInterlocks::requestedMode).toSet()
        assertEquals(HvacInterlocks.AirMode.entries.toSet(), modes)
        assertNull(HvacInterlocks.requestedMode(VehicleControlId.HVAC_REAR_DEFOG_ON))
        assertNull(HvacInterlocks.requestedMode(VehicleControlId.HVAC_AC_ON))
    }

    @Test fun climateActuationWithoutHardwareEvidenceIsDeniedByProtocolEngine() = kotlinx.coroutines.runBlocking {
        // Synthetic profile intentionally confined to unit test source.
        val synthetic = GmlanDeviceControl.VerifiedAction(
            VehicleControlId.HVAC_RECIRCULATE, "2G1FA1E3XC0000001", 2012,
            "SYNTHETIC_HVAC", 12648907L, "fixture-only/NEVER-USE",
            0x6A, byteArrayOf(1), 1
        )
        val admission = GmlanDeviceControl.Admission(
            "2G1FA1E3XC0000001", 2012, "SYNTHETIC_HVAC",
            12648907L, true, true, true, 13200, true, true, true
        )
        var frames = 0
        val transport = object: GmlanDeviceControl.Transport {
            override suspend fun <T> exclusive(block: suspend () -> T): T = block()
            override suspend fun exchange(request: ByteArray): ByteArray {
                frames++
                throw AssertionError("unqualified climate actuator command sent")
            }
            override fun samePhysicalConnection(): Boolean = true
        }
        val denied = GmlanDeviceControl.execute(synthetic, admission, transport) { true }
        assertEquals(GmlanDeviceControl.Outcome.REFUSED, denied.outcome)
        assertEquals(0, frames)
        val stillDenied = GmlanDeviceControl.execute(synthetic,
            admission.copy(verifiedEquippedControls = setOf(VehicleControlId.HVAC_RECIRCULATE)),
            transport) { true }
        assertEquals(GmlanDeviceControl.Outcome.REFUSED, stillDenied.outcome)
        assertEquals(0, frames)
    }
}

package com.camarodiag.gen5.control

/**
 * 2012 Camaro manual HVAC operating constraints. These are admission checks
 * for future verified OEM actuator transactions, NOT diagnostic command IDs.
 * Do not substitute selected UI buttons for a live controller observation.
 */
object HvacInterlocks {
    enum class AirMode { FACE, FACE_AND_FLOOR, FLOOR, DEFOG_WINDSHIELD_AND_FLOOR, DEFROST_WINDSHIELD }

    /** Null mode means unknown physical position, so recirculation is denied. */
    fun mayRequestRecirculation(observedAirMode: AirMode?): Boolean =
        observedAirMode != null &&
            observedAirMode != AirMode.DEFOG_WINDSHIELD_AND_FLOOR &&
            observedAirMode != AirMode.DEFROST_WINDSHIELD

    /** Front demisting/defrosting must be handled as two distinct OEM modes. */
    fun requestedMode(action: VehicleControlId): AirMode? = when(action) {
        VehicleControlId.HVAC_VENT_FACE -> AirMode.FACE
        VehicleControlId.HVAC_VENT_FACE_FLOOR -> AirMode.FACE_AND_FLOOR
        VehicleControlId.HVAC_VENT_FLOOR -> AirMode.FLOOR
        VehicleControlId.HVAC_DEFOG_WINDSHIELD_FLOOR -> AirMode.DEFOG_WINDSHIELD_AND_FLOOR
        VehicleControlId.HVAC_DEFROST_WINDSHIELD -> AirMode.DEFROST_WINDSHIELD
        else -> null
    }

    /**
     * A safety gate independent of message encoding.
     * Each climate button requires an actually observed equipment match,
     * not merely its presence in an on-screen catalog.
     */
    fun admitted(control: VehicleControlId, observedMode: AirMode?,
                 verifiedEquippedControls: Set<VehicleControlId>): Boolean {
        if (!control.name.startsWith("HVAC_")) return true
        if (control !in verifiedEquippedControls) return false
        return control != VehicleControlId.HVAC_RECIRCULATE ||
            mayRequestRecirculation(observedMode)
    }
}

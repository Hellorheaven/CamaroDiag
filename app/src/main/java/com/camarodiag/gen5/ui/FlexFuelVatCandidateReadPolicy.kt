package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.domain.model.VehicleProfile
import java.util.Locale

/**
 * Admission policy for the optional, read-only FlexFuel VAT candidate survey.
 *
 * A transport profile is only a capability. This policy additionally requires
 * the selected 2012 LFX vehicle, a matching physical Camaro, an attributed
 * physical ECM VIN, and the expected GM identity observation on the same
 * responder. It never authorizes a write.
 */
internal object FlexFuelVatCandidateReadPolicy {
    data class GmlanObservation(
        val vin: String,
        val operatingSystemId: Long,
        val responseCanId: String
    )

    data class Input(
        val vehicle: VehicleProfile,
        val matchingPhysicalCamaro: Boolean,
        val demoMode: Boolean,
        val simulationActive: Boolean,
        val identityFromSimulation: Boolean,
        val physicalEcmVinMode09Matched: Boolean,
        val mode09Vin: String,
        val mode09VinMatches: Boolean,
        val gmlanIdentity: GmlanObservation?,
        val gmlanIdentityFailed: Boolean,
        val availableUdsReadProfiles: Set<Int>
    )

    fun allows(input: Input): Boolean {
        val vin = input.vehicle.vin.trim().uppercase(Locale.ROOT)
        val gmlan = input.gmlanIdentity
        return Lfx2012FuelReadOnly.isTargetProfile(
            input.vehicle.modelYear, input.vehicle.engine.rpo, vin
        ) &&
            input.matchingPhysicalCamaro &&
            !input.demoMode &&
            !input.simulationActive &&
            !input.identityFromSimulation &&
            input.physicalEcmVinMode09Matched &&
            input.mode09Vin == vin &&
            input.mode09VinMatches &&
            !input.gmlanIdentityFailed &&
            gmlan?.let {
                it.vin == vin &&
                    it.operatingSystemId == 12648907L &&
                    it.responseCanId.removePrefix("0x").removePrefix("0X")
                        .equals("7E8", ignoreCase = true)
            } == true &&
            33 in input.availableUdsReadProfiles
    }
}
